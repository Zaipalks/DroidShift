pub mod fs_extract;
pub mod payload;
pub mod proto;

use std::fs::{self, File};
use std::io::{BufReader, BufWriter, Read, Write};
use std::path::Path;
use zip::ZipArchive;

pub fn extract_firmware_zip<F>(zip_path: &str, out_dir: &str, mut on_progress: F) -> Result<String, String>
where
    F: FnMut(&str),
{
    on_progress("📦 Открытие ZIP-архива прошивки...");
    let file = File::open(zip_path).map_err(|e| format!("Не удалось открыть архив: {}", e))?;
    let mut archive = ZipArchive::new(BufReader::with_capacity(1024 * 1024, file))
        .map_err(|e| format!("Ошибка чтения ZIP: {}", e))?;

    let out_path = Path::new(out_dir);
    fs::create_dir_all(out_path).map_err(|e| e.to_string())?;

    let mut found_payload = false;

    for i in 0..archive.len() {
        let mut entry = archive.by_index(i).map_err(|e| e.to_string())?;
        let name = entry.name().to_string();

        if name == "payload.bin" || name.ends_with(".img") {
            let total_mb = entry.size() / (1024 * 1024);
            let dest_file_path = out_path.join(Path::new(&name).file_name().unwrap());
            let raw_out = File::create(&dest_file_path).map_err(|e| e.to_string())?;
            let mut out_file = BufWriter::with_capacity(1024 * 1024, raw_out);

            let mut buf = vec![0u8; 1024 * 1024];
            let mut copied = 0u64;
            let mut last_report = 0u64;

            loop {
                let n = entry.read(&mut buf).map_err(|e| e.to_string())?;
                if n == 0 {
                    break;
                }
                out_file.write_all(&buf[..n]).map_err(|e| e.to_string())?;
                copied += n as u64;

                if copied - last_report >= 100 * 1024 * 1024 {
                    last_report = copied;
                    let cur_mb = copied / (1024 * 1024);
                    let pct = if total_mb > 0 { (cur_mb * 100) / total_mb } else { 0 };
                    on_progress(&format!("📦 Извлечение {}: {} / {} МБ ({}%)", name, cur_mb, total_mb, pct));
                }
            }
            out_file.flush().map_err(|e| e.to_string())?;
            found_payload = true;
        }
    }

    if !found_payload {
        return Err("Внутри архива не найден payload.bin или .img образы".to_string());
    }

    let payload_path = out_path.join("payload.bin");
    if payload_path.exists() {
        let res = payload::unpack_payload_partitions(payload_path.to_str().unwrap(), out_dir, &mut on_progress)?;
        let _ = fs::remove_file(&payload_path);
        return Ok(res);
    }

    Ok(format!("✅ Образы извлечены в {}", out_dir))
}
