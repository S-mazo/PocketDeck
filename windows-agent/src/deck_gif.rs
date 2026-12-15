//! Local-only GIF import and compact deck encoding. The on-wire limits stay unchanged.
use anyhow::{bail, ensure, Context, Result};
use image::codecs::gif::{GifDecoder, GifEncoder, Repeat};
use image::imageops::{resize, FilterType};
use image::{AnimationDecoder, Delay, Frame, ImageDecoder, Limits, RgbaImage};
use std::io::{self, Cursor, Read, Write};
use std::path::Path;

pub(crate) const MAX_GIF: usize = 1024 * 1024;
const MAX_GIF_SIDE: u16 = 256;
const MAX_GIF_FRAMES: usize = 180;
const MAX_DECODE_PIXELS: u64 = 8_388_608;
const INPUT_BYTES: usize = 24 * 1024 * 1024;
const INPUT_SIDE: u16 = 2048;
const INPUT_FRAMES: usize = 450;
const INPUT_CANVAS_PIXELS: u64 = 160_000_000;
const CORRUPT: &str =
    "El GIF no se pudo leer. Vuelve a exportarlo como GIF animado e inténtalo de nuevo.";

#[derive(Clone, Copy, Debug)]
struct GifInfo {
    width: u16,
    height: u16,
    frames: usize,
}

impl GifInfo {
    fn pixel_budget(self) -> u64 {
        u64::from(self.width) * u64::from(self.height) * self.frames as u64
    }

    fn fits_deck(self, bytes: usize) -> bool {
        bytes <= MAX_GIF
            && self.width <= MAX_GIF_SIDE
            && self.height <= MAX_GIF_SIDE
            && self.frames <= MAX_GIF_FRAMES
            && self.pixel_budget() <= MAX_DECODE_PIXELS
    }
}

fn bounded_file(path: &Path, limit: usize) -> Result<Vec<u8>> {
    let file = std::fs::File::open(path).context("No se pudo abrir el GIF.")?;
    let metadata = file.metadata()?;
    ensure!(metadata.is_file(), "Selecciona un archivo GIF local.");
    let oversized = if limit == INPUT_BYTES {
        "El GIF pesa más de 24 MB. Recórtalo o redúcelo antes de importar."
    } else {
        "El icono supera el tamaño permitido."
    };
    ensure!(metadata.len() <= limit as u64, "{oversized}");
    let mut bytes = Vec::new();
    file.take((limit + 1) as u64).read_to_end(&mut bytes)?;
    ensure!(bytes.len() <= limit, "{oversized}");
    Ok(bytes)
}

pub(crate) fn read_deck_file(path: &Path) -> Result<Vec<u8>> {
    bounded_file(path, MAX_GIF)
}

pub(crate) fn import_file(path: &Path) -> Result<Vec<u8>> {
    normalize(bounded_file(path, INPUT_BYTES)?)
}

fn dim(bytes: &[u8], index: usize) -> u16 {
    u16::from_le_bytes([bytes[index], bytes[index + 1]])
}

fn palette_bytes(flag: u8) -> usize {
    if flag & 0x80 == 0 {
        0
    } else {
        3 << ((flag & 7) + 1)
    }
}

fn skip_blocks(bytes: &[u8], at: &mut usize) -> Option<()> {
    loop {
        let len = *bytes.get(*at)? as usize;
        *at += 1;
        if len == 0 {
            return Some(());
        }
        bytes.get(*at..*at + len)?;
        *at += len;
    }
}

fn parse(bytes: &[u8]) -> Option<GifInfo> {
    if bytes.len() < 14 || !matches!(&bytes[..6], b"GIF87a" | b"GIF89a") {
        return None;
    }
    let width = dim(bytes, 6);
    let height = dim(bytes, 8);
    if width == 0 || height == 0 {
        return None;
    }
    let mut at = 13 + palette_bytes(bytes[10]);
    let mut frames = 0;
    loop {
        match *bytes.get(at)? {
            0x3b if frames > 0 && at + 1 == bytes.len() => {
                return Some(GifInfo {
                    width,
                    height,
                    frames,
                })
            }
            0x21 => {
                bytes.get(at + 1)?;
                at += 2;
                skip_blocks(bytes, &mut at)?;
            }
            0x2c => {
                let data = bytes.get(at + 1..at + 10)?;
                let (x, y, w, h) = (dim(data, 0), dim(data, 2), dim(data, 4), dim(data, 6));
                if w == 0
                    || h == 0
                    || u32::from(x) + u32::from(w) > u32::from(width)
                    || u32::from(y) + u32::from(h) > u32::from(height)
                {
                    return None;
                }
                frames += 1;
                at += 10 + palette_bytes(data[8]);
                if !matches!(bytes.get(at), Some(2..=8)) {
                    return None;
                }
                at += 1;
                skip_blocks(bytes, &mut at)?;
            }
            _ => return None,
        }
    }
}

pub(crate) fn valid_gif(bytes: &[u8]) -> Option<()> {
    if bytes.len() > MAX_GIF {
        return None;
    }
    parse(bytes)
        .filter(|info| info.fits_deck(bytes.len()))
        .map(|_| ())
}

#[derive(Debug)]
struct Portion {
    pixels: RgbaImage,
    representative_ms: u32,
    duration_ms: u32,
}

fn fitted_size(width: u32, height: u32, cap: u32) -> (u32, u32) {
    let major = width.max(height);
    if major <= cap {
        return (width, height);
    }
    (
        ((width * cap + major / 2) / major).max(1),
        ((height * cap + major / 2) / major).max(1),
    )
}

fn scaled(frame: &RgbaImage, cap: u32) -> RgbaImage {
    let (w, h) = fitted_size(frame.width(), frame.height(), cap);
    if (w, h) == frame.dimensions() {
        frame.clone()
    } else {
        // Nearest preserves hard transparency edges and avoids large resize scratch buffers.
        resize(frame, w, h, FilterType::Nearest)
    }
}

fn normalize(bytes: Vec<u8>) -> Result<Vec<u8>> {
    let info = parse(&bytes).context(CORRUPT)?;
    ensure!(
        info.width <= INPUT_SIDE && info.height <= INPUT_SIDE,
        "El GIF supera los 2048 × 2048 píxeles. Redúcelo antes de importar."
    );
    ensure!(
        info.frames <= INPUT_FRAMES && info.pixel_budget() <= INPUT_CANVAS_PIXELS,
        "La animación es demasiado larga para ese tamaño. Recorta el GIF o baja su resolución."
    );
    let fits = info.fits_deck(bytes.len());
    let mut decoder = GifDecoder::new(Cursor::new(&bytes)).context(CORRUPT)?;
    let mut limits = Limits::default();
    limits.max_image_width = Some(u32::from(INPUT_SIDE));
    limits.max_image_height = Some(u32::from(INPUT_SIDE));
    limits.max_alloc = Some(80 * 1024 * 1024);
    decoder.set_limits(limits).context(CORRUPT)?;

    const FIRST_COUNT: usize = 96;
    const FIRST_SIDE: u32 = 128;
    let stride = info.frames.div_ceil(FIRST_COUNT).max(1);
    let mut frames = Vec::<Portion>::new();
    let mut decoded = 0;
    // Decode every frame, including the ones we won't copy to the icon:
    // disposal must be applied in order and damaged frames are not silently skipped.
    for (index, frame) in decoder.into_frames().enumerate() {
        let frame = frame.context(CORRUPT)?;
        ensure!(index < info.frames, "{CORRUPT}");
        decoded += 1;
        if fits {
            continue;
        }
        let (numer, denom) = frame.delay().numer_denom_ms();
        let ms = if numer == 0 {
            100
        } else {
            (numer / denom.max(1)).max(10)
        };
        if index % stride == 0 {
            frames.push(Portion {
                pixels: scaled(frame.buffer(), FIRST_SIDE),
                representative_ms: ms,
                duration_ms: ms,
            });
        } else {
            let group = frames.last_mut().context(CORRUPT)?;
            if ms > group.representative_ms {
                group.pixels = scaled(frame.buffer(), FIRST_SIDE);
                group.representative_ms = ms;
            }
            group.duration_ms = group.duration_ms.saturating_add(ms);
        }
    }
    ensure!(decoded == info.frames, "{CORRUPT}");
    if fits {
        return Ok(bytes);
    }

    for (side, count) in [(FIRST_SIDE, FIRST_COUNT), (96, 72), (72, 48), (48, 24)] {
        if let Some(result) = encode(&frames, side, count)? {
            return Ok(result);
        }
    }
    bail!(
        "No se pudo reducir el GIF para el botón. Prueba un recorte más corto o con menos cuadros."
    );
}

#[derive(Default)]
struct LimitedWriter {
    bytes: Vec<u8>,
    overflow: bool,
}

impl Write for LimitedWriter {
    fn write(&mut self, buf: &[u8]) -> io::Result<usize> {
        if buf.len() > MAX_GIF.saturating_sub(self.bytes.len()) {
            self.overflow = true;
            return Err(io::Error::other("deck GIF output budget exhausted"));
        }
        self.bytes.extend_from_slice(buf);
        Ok(buf.len())
    }

    fn flush(&mut self) -> io::Result<()> {
        Ok(())
    }
}

fn encode(frames: &[Portion], side: u32, max_frames: usize) -> Result<Option<Vec<u8>>> {
    let mut output = LimitedWriter::default();
    let stride = frames.len().div_ceil(max_frames).max(1);
    let result = (|| {
        let mut writer = GifEncoder::new_with_speed(&mut output, 30);
        writer.set_repeat(Repeat::Infinite)?;
        for group in frames.chunks(stride) {
            let mut key = &group[0];
            let mut ms = 0u32;
            for frame in group {
                if frame.representative_ms > key.representative_ms {
                    key = frame;
                }
                ms = ms.saturating_add(frame.duration_ms);
            }
            writer.encode_frame(Frame::from_parts(
                scaled(&key.pixels, side),
                0,
                0,
                Delay::from_numer_denom_ms(ms.min(655_350), 1),
            ))?;
        }
        Ok::<(), image::ImageError>(())
    })();
    if output.overflow {
        return Ok(None);
    }
    result.context("No se pudo guardar la animación del botón.")?;
    ensure!(
        valid_gif(&output.bytes).is_some(),
        "No se pudo validar el GIF reducido."
    );
    Ok(Some(output.bytes))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn fixture(width: u32, height: u32, count: usize, noisy: bool) -> Vec<u8> {
        let mut result = Vec::new();
        {
            let mut encoder = GifEncoder::new_with_speed(&mut result, 30);
            encoder.set_repeat(Repeat::Infinite).unwrap();
            let mut state = 0x1234_5678u32;
            for i in 0..count {
                let frame = RgbaImage::from_fn(width, height, |x, y| {
                    if noisy {
                        state ^= state << 13;
                        state ^= state >> 17;
                        state ^= state << 5;
                        let [r, g, b, a] = state.to_le_bytes();
                        image::Rgba([r, g, b, if a < 32 { 0 } else { 255 }])
                    } else {
                        image::Rgba([
                            i as u8,
                            x as u8,
                            y as u8,
                            if x < width / 2 { 0 } else { 255 },
                        ])
                    }
                });
                encoder
                    .encode_frame(Frame::from_parts(
                        frame,
                        0,
                        0,
                        Delay::from_numer_denom_ms(if i == 0 { 260 } else { 90 }, 1),
                    ))
                    .unwrap();
            }
        }
        result
    }

    fn decoded(bytes: &[u8]) -> Vec<Frame> {
        GifDecoder::new(Cursor::new(bytes))
            .unwrap()
            .into_frames()
            .collect_frames()
            .unwrap()
    }

    fn runtime_ms(frames: &[Frame]) -> u32 {
        frames
            .iter()
            .map(|f| {
                let (n, d) = f.delay().numer_denom_ms();
                n / d
            })
            .sum()
    }

    #[test]
    fn normalizes_oversized_animated_gif_and_keeps_timing_and_transparency() {
        let raw = fixture(560, 280, 12, false);
        assert!(valid_gif(&raw).is_none());
        let optimized = normalize(raw).unwrap();
        let frames = decoded(&optimized);
        assert!(valid_gif(&optimized).is_some());
        assert_eq!(
            (frames[0].buffer().width(), frames[0].buffer().height()),
            (128, 64)
        );
        assert_eq!(frames.len(), 12);
        assert_eq!(runtime_ms(&frames), 260 + 11 * 90);
        assert_eq!(frames[0].buffer().get_pixel(10, 10).0[3], 0);
        assert_eq!(frames[1].buffer().get_pixel(100, 40).0[3], 255);
    }

    #[test]
    fn compresses_gif_over_wire_byte_budget_without_making_it_static() {
        let raw = fixture(152, 152, 96, true);
        assert!(
            raw.len() > MAX_GIF,
            "fixture compressed below byte threshold: {}",
            raw.len()
        );
        let optimized = normalize(raw).unwrap();
        let frames = decoded(&optimized);
        assert!(optimized.len() <= MAX_GIF);
        assert!(valid_gif(&optimized).is_some());
        assert!(frames.len() > 1);
        assert_eq!(runtime_ms(&frames), 260 + 95 * 90);
    }

    #[test]
    fn keeps_small_gif_intact_and_rejects_damaged_or_pathological_assets() {
        let raw = fixture(24, 24, 2, false);
        assert_eq!(normalize(raw.clone()).unwrap(), raw);
        assert!(normalize(raw[..raw.len() - 1].to_vec())
            .unwrap_err()
            .to_string()
            .contains("Vuelve"));
        let mut oversized = raw;
        oversized[6..8].copy_from_slice(&2049u16.to_le_bytes());
        assert!(normalize(oversized)
            .unwrap_err()
            .to_string()
            .contains("2048"));
        let mut decompression_bomb = fixture(2, 2, 451, false);
        decompression_bomb[6..8].copy_from_slice(&2048u16.to_le_bytes());
        decompression_bomb[8..10].copy_from_slice(&2048u16.to_le_bytes());
        assert!(normalize(decompression_bomb)
            .unwrap_err()
            .to_string()
            .contains("Recorta"));
    }
}
