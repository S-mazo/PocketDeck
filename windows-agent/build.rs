use std::{
    env, fs,
    path::{Path, PathBuf},
    process::{Command, ExitStatus},
};

fn main() {
    println!("cargo:rerun-if-changed=assets/pocketdeck.ico");
    println!("cargo:rerun-if-changed=assets/pocketdeck.rc");
    println!("cargo:rerun-if-env-changed=WindowsSdkVerBinPath");
    if env::var("CARGO_CFG_TARGET_OS").as_deref() != Ok("windows")
        || env::var("CARGO_CFG_TARGET_ENV").as_deref() != Ok("msvc")
    {
        return;
    }
    let out = PathBuf::from(env::var_os("OUT_DIR").expect("OUT_DIR"));
    let compiled = out.join("pocketdeck.res");
    let assets = PathBuf::from(env::var_os("CARGO_MANIFEST_DIR").expect("CARGO_MANIFEST_DIR"))
        .join("assets");
    let components: Vec<_> = [
        env!("CARGO_PKG_VERSION_MAJOR"),
        env!("CARGO_PKG_VERSION_MINOR"),
        env!("CARGO_PKG_VERSION_PATCH"),
    ]
    .iter()
    .map(|part| {
        part.parse::<u16>()
            .expect("Windows version part exceeds 65535")
    })
    .collect();
    let binary_version = format!("{},{},{},0", components[0], components[1], components[2]);
    let generated = out.join("pocketdeck.rc");
    let template =
        fs::read_to_string(assets.join("pocketdeck.rc")).expect("Windows resource template");
    fs::write(
        &generated,
        template
            .replace("@VERSION_NUMBER@", &binary_version)
            .replace("@VERSION_TEXT@", env!("CARGO_PKG_VERSION")),
    )
    .expect("generated Windows resources");
    let compile = |rc: &Path| -> std::io::Result<ExitStatus> {
        Command::new(rc)
            .current_dir(&assets)
            .args(["/nologo", "/fo"])
            .arg(&compiled)
            .arg(&generated)
            .status()
    };
    let success = resource_compilers()
        .into_iter()
        .any(|rc| compile(&rc).is_ok_and(|status| status.success()));
    if success {
        println!(
            "cargo:rustc-link-arg-bin=pocketdeck-agent={}",
            compiled.display()
        );
    } else {
        println!("cargo:warning=Windows SDK rc.exe not available; executable has no embedded PocketDeck icon or version details");
    }
}

fn resource_compilers() -> Vec<PathBuf> {
    let mut result = vec![PathBuf::from("rc.exe")];
    let host = match env::var("HOST").unwrap_or_default().split('-').next() {
        Some("aarch64") => "arm64",
        Some("i686") => "x86",
        _ => "x64",
    };
    if let Some(path) = env::var_os("WindowsSdkVerBinPath") {
        result.push(PathBuf::from(path).join(host).join("rc.exe"));
    }
    if let Some(path) = env::var_os("ProgramFiles(x86)") {
        let kits = PathBuf::from(path)
            .join("Windows Kits")
            .join("10")
            .join("bin");
        let mut versions: Vec<_> = fs::read_dir(&kits)
            .into_iter()
            .flatten()
            .flatten()
            .filter(|entry| entry.file_name().to_string_lossy().starts_with("10."))
            .map(|entry| entry.path())
            .collect();
        versions.sort_unstable_by(|a, b| b.cmp(a));
        for version in versions {
            result.push(version.join(host).join("rc.exe"));
        }
        result.push(kits.join(host).join("rc.exe"));
    }
    result
}
