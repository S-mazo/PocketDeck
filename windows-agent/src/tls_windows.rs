use anyhow::{ensure, Result};
use std::ffi::c_void;
use std::fs::{File, OpenOptions};
use std::io::{Read, Write};
use std::os::windows::fs::{MetadataExt, OpenOptionsExt};
use std::os::windows::io::AsRawHandle;
use std::path::{Path, PathBuf};
use std::ptr::null_mut;

type Handle = *mut c_void;
#[link(name = "advapi32")]
extern "system" {
    fn OpenProcessToken(process: Handle, access: u32, token: *mut Handle) -> i32;
    fn GetTokenInformation(
        token: Handle,
        class: u32,
        info: *mut c_void,
        len: u32,
        needed: *mut u32,
    ) -> i32;
    fn ConvertSidToStringSidW(sid: *const c_void, out: *mut *mut u16) -> i32;
    fn ConvertStringSecurityDescriptorToSecurityDescriptorW(
        s: *const u16,
        rev: u32,
        sd: *mut Handle,
        size: *mut u32,
    ) -> i32;
    fn SetKernelObjectSecurity(handle: Handle, info: u32, sd: Handle) -> i32;
    fn GetSecurityInfo(
        handle: Handle,
        kind: u32,
        info: u32,
        owner: *mut Handle,
        group: *mut Handle,
        dacl: *mut Handle,
        sacl: *mut Handle,
        sd: *mut Handle,
    ) -> u32;
    fn EqualSid(a: Handle, b: Handle) -> i32;
}
#[link(name = "kernel32")]
extern "system" {
    fn GetCurrentProcess() -> Handle;
    fn CloseHandle(handle: Handle) -> i32;
    fn LocalFree(mem: Handle) -> Handle;
    fn GetFileInformationByHandle(handle: Handle, info: *mut FileInfo) -> i32;
}
#[repr(C)]
#[derive(Default)]
struct FileInfo {
    attrs: u32,
    creation: [u32; 2],
    access: [u32; 2],
    write: [u32; 2],
    volume: u32,
    size_high: u32,
    size_low: u32,
    links: u32,
    index_high: u32,
    index_low: u32,
}
fn check(ok: i32) -> Result<()> {
    if ok == 0 {
        Err(std::io::Error::last_os_error().into())
    } else {
        Ok(())
    }
}
struct Local(Handle);
impl Drop for Local {
    fn drop(&mut self) {
        unsafe {
            LocalFree(self.0);
        }
    }
}
struct Token(Handle);
impl Drop for Token {
    fn drop(&mut self) {
        unsafe {
            CloseHandle(self.0);
        }
    }
}

struct Security {
    // Aligned storage containing TOKEN_USER and its SID.
    token_info: Vec<usize>,
    sd: Local,
}
impl Security {
    fn new() -> Result<Self> {
        unsafe {
            let mut token = null_mut();
            check(OpenProcessToken(GetCurrentProcess(), 8, &mut token))?;
            let token = Token(token);
            let mut needed = 0;
            GetTokenInformation(token.0, 1, null_mut(), 0, &mut needed);
            ensure!(needed > 0, "No se pudo obtener el SID del usuario");
            let mut buf = vec![
                0usize;
                (needed as usize + std::mem::size_of::<usize>() - 1)
                    / std::mem::size_of::<usize>()
            ];
            check(GetTokenInformation(
                token.0,
                1,
                buf.as_mut_ptr().cast(),
                needed,
                &mut needed,
            ))?;
            let sid = *(buf.as_ptr() as *const Handle);
            let mut s = null_mut();
            check(ConvertSidToStringSidW(sid, &mut s))?;
            let _s = Local(s.cast());
            let mut len = 0;
            while *s.add(len) != 0 {
                len += 1;
            }
            let sid_text = String::from_utf16(std::slice::from_raw_parts(s, len))?;
            let sddl: Vec<u16> = format!("D:P(A;OICI;FA;;;{sid_text})(A;OICI;FA;;;SY)")
                .encode_utf16()
                .chain(Some(0))
                .collect();
            let mut sd = null_mut();
            check(ConvertStringSecurityDescriptorToSecurityDescriptorW(
                sddl.as_ptr(),
                1,
                &mut sd,
                null_mut(),
            ))?;
            Ok(Self {
                token_info: buf,
                sd: Local(sd),
            })
        }
    }
    fn protect(&self, file: &File) -> Result<()> {
        unsafe {
            let handle = file.as_raw_handle();
            let mut owner = null_mut();
            let mut sd = null_mut();
            let status = GetSecurityInfo(
                handle,
                1,
                1,
                &mut owner,
                null_mut(),
                null_mut(),
                null_mut(),
                &mut sd,
            );
            if status != 0 {
                return Err(std::io::Error::from_raw_os_error(status as i32).into());
            }
            let _sd = Local(sd);
            let user = *(self.token_info.as_ptr() as *const Handle);
            ensure!(
                !owner.is_null() && EqualSid(owner, user) != 0,
                "El propietario no es el usuario actual"
            );
            check(SetKernelObjectSecurity(handle, 0x80000004, self.sd.0))
        }
    }
}
fn verify(file: &File, directory: bool) -> Result<()> {
    let meta = file.metadata()?;
    ensure!(
        meta.file_attributes() & 0x400 == 0,
        "Se rechazó un punto de reanálisis"
    );
    ensure!(meta.is_dir() == directory, "Tipo de archivo inesperado");
    if !directory {
        let mut info = FileInfo::default();
        unsafe {
            check(GetFileInformationByHandle(file.as_raw_handle(), &mut info))?;
        }
        ensure!(info.links == 1, "Se rechazó un archivo con enlaces duros");
    }
    Ok(())
}

/// Keep every ancestor open without delete sharing until all TLS I/O finishes.
pub struct TlsDir {
    path: PathBuf,
    _locks: Vec<File>,
    security: Security,
}
impl TlsDir {
    pub fn open(path: &Path) -> Result<Self> {
        let path = if path.is_absolute() {
            path.to_path_buf()
        } else {
            std::env::current_dir()?.join(path)
        };
        ensure!(
            !path
                .components()
                .any(|c| matches!(c, std::path::Component::ParentDir)),
            "Ruta TLS con .. no admitida"
        );
        let security = Security::new()?;
        let mut locks = Vec::new();
        let mut current = PathBuf::new();
        for part in path.components() {
            current.push(part.as_os_str());
            if matches!(part, std::path::Component::Prefix(_)) {
                continue;
            }
            let is_target = current == path;
            let open_dir = || {
                OpenOptions::new()
                    .access_mode(if is_target { 0x60080 } else { 0x80 })
                    .share_mode(3)
                    .custom_flags(0x02200000)
                    .open(&current)
            };
            let f = match open_dir() {
                Ok(f) => f,
                Err(e) if e.kind() == std::io::ErrorKind::NotFound => {
                    std::fs::create_dir(&current)?;
                    open_dir()?
                }
                Err(e) => return Err(e.into()),
            };
            verify(&f, true)?;
            if is_target {
                security.protect(&f)?;
            }
            locks.push(f);
        }
        ensure!(!locks.is_empty(), "Ruta TLS inválida");
        Ok(Self {
            path,
            _locks: locks,
            security,
        })
    }
    fn file(&self, name: &str, write: bool) -> Result<File> {
        ensure!(
            !name.contains(['\\', '/']) && name != "." && name != "..",
            "Nombre inválido"
        );
        let f = OpenOptions::new()
            .access_mode(0x80060000 | if write { 0x40000000 } else { 0 })
            .share_mode(1)
            .custom_flags(0x00200000)
            .write(write)
            .create(write)
            .open(self.path.join(name))?;
        verify(&f, false)?;
        self.security.protect(&f)?;
        Ok(f)
    }
    pub fn read(&self, name: &str) -> Result<Vec<u8>> {
        let mut f = self.file(name, false)?;
        let mut data = Vec::new();
        f.read_to_end(&mut data)?;
        Ok(data)
    }
    pub fn write(&self, name: &str, data: &[u8]) -> Result<()> {
        let mut f = self.file(name, true)?;
        f.set_len(0)?;
        f.write_all(data)?;
        f.sync_all()?;
        Ok(())
    }
    pub fn exists(&self, name: &str) -> Result<bool> {
        match self.file(name, false) {
            Ok(_) => Ok(true),
            Err(e)
                if e.downcast_ref::<std::io::Error>()
                    .is_some_and(|e| e.kind() == std::io::ErrorKind::NotFound) =>
            {
                Ok(false)
            }
            Err(e) => Err(e.context("No se pudo proteger el archivo TLS")),
        }
    }
}
