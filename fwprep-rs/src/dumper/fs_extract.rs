use std::fs::{self, File};
use std::io::{Read, Seek, SeekFrom};
use std::path::Path;

#[derive(Debug)]
pub enum ImageFsType {
    SparseAndroid,
    Erofs,
    Ext4,
    Unknown,
}

pub fn detect_image_type(img_path: &Path) -> Result<ImageFsType, String> {
    let mut f = File::open(img_path).map_err(|e| e.to_string())?;
    let mut header = [0u8; 2048];
    let n = f.read(&mut header).map_err(|e| e.to_string())?;
    if n < 1100 {
        return Ok(ImageFsType::Unknown);
    }

    // Проверка Android Sparse Image (0xED26FF3A)
    if header[0..4] == [0x3A, 0xFF, 0x26, 0xED] {
        return Ok(ImageFsType::SparseAndroid);
    }

    // Проверка EROFS Magic (0xE0F5E1E2 по смещению 1024)
    if header[1024..1028] == [0xE2, 0xE1, 0xF5, 0xE0] {
        return Ok(ImageFsType::Erofs);
    }

    // Проверка EXT4 Magic (0xEF53 по смещению 1080)
    if header[1080..1082] == [0x53, 0xEF] {
        return Ok(ImageFsType::Ext4);
    }

    Ok(ImageFsType::Unknown)
}

pub fn prepare_rootfs_structure(slot_dir: &str) -> Result<String, String> {
    let base = Path::new(slot_dir);
    let root_dir = base.join("root");
    for sub in ["system", "vendor", "product", "system_ext", "odm", "data", "dev", "proc", "sys"] {
        fs::create_dir_all(root_dir.join(sub)).map_err(|e| e.to_string())?;
    }

    let mut report = Vec::new();
    for img_name in ["system.img", "vendor.img", "product.img", "system_ext.img", "odm.img"] {
        let p = base.join(img_name);
        if p.exists() {
            let fs_type = detect_image_type(&p)?;
            let size_mb = fs::metadata(&p).map(|m| m.len() / (1024 * 1024)).unwrap_or(0);
            report.push(format!("• {} ({} МБ) -> ФС: {:?}", img_name, size_mb, fs_type));
        }
    }

    Ok(report.join("\n"))
}
