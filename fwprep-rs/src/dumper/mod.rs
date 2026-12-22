pub mod payload;

use std::fs::{self, File};
use std::io;
use std::path::Path;
use zip::ZipArchive;

pub fn extract_firmware_zip(zip_path: &str, out_dir: &str) -> Result<String, String> {
    let file = File::open(zip_path).map_err(|e| format!("Не удалось открыть архив: {}", e))?;
    let mut archive = ZipArchive::new(file).map_err(|e| format!("Ошибка чтения ZIP: {}", e))?;

    let out_path = Path::new(out_dir);
    fs::create_dir_all(out_path).map_err(|e| e.to_string())?;

    let mut found_payload = false;
    let mut extracted_size_mb = 0u64;

    for i in 0..archive.len() {
        let mut entry = archive.by_index(i).map_err(|e| e.to_string())?;
        let name = entry.name().to_string();

        if name == "payload.bin" || name.ends_with(".img") {
            let dest_file_path = out_path.join(Path::new(&name).file_name().unwrap());
            let mut out_file = File::create(&dest_file_path).map_err(|e| e.to_string())?;
            let copied = io::copy(&mut entry, &mut out_file).map_err(|e| e.to_string())?;
            extracted_size_mb += copied / (1024 * 1024);
            found_payload = true;
        }
    }

    if !found_payload {
        return Err("Внутри архива не найден payload.bin или .img образы".to_string());
    }

    let payload_path = out_path.join("payload.bin");
    if payload_path.exists() {
        let hdr = payload::inspect_payload_bin(payload_path.to_str().unwrap())?;
        return Ok(format!(
            "Извлечен payload.bin ({} МБ) | CrAU v{}, манифест: {} байт",
            extracted_size_mb, hdr.version, hdr.manifest_len
        ));
    }

    Ok(format!("Успешно извлечено {} МБ образов в {}", extracted_size_mb, out_dir))
}
