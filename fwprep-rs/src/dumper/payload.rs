use std::fs::File;
use std::io::{Read, Seek, SeekFrom};

pub struct PayloadHeader {
    pub version: u64,
    pub manifest_len: u64,
    pub metadata_sig_len: u32,
    pub data_offset: u64,
}

pub fn inspect_payload_bin(path: &str) -> Result<PayloadHeader, String> {
    let mut f = File::open(path).map_err(|e| format!("Не открыт payload.bin: {}", e))?;
    let mut magic = [0u8; 4];
    f.read_exact(&mut magic).map_err(|e| e.to_string())?;

    if &magic != b"CrAU" {
        return Err("Файл не является валидным Android OTA payload.bin (нет сигнатуры CrAU)".into());
    }

    let mut buf8 = [0u8; 8];
    f.read_exact(&mut buf8).map_err(|e| e.to_string())?;
    let version = u64::from_be_bytes(buf8);

    f.read_exact(&mut buf8).map_err(|e| e.to_string())?;
    let manifest_len = u64::from_be_bytes(buf8);

    let mut metadata_sig_len = 0u32;
    if version >= 2 {
        let mut buf4 = [0u8; 4];
        f.read_exact(&mut buf4).map_err(|e| e.to_string())?;
        metadata_sig_len = u32::from_be_bytes(buf4);
    }

    let pos = f.stream_position().map_err(|e| e.to_string())?;
    let data_offset = pos + manifest_len + (metadata_sig_len as u64);

    Ok(PayloadHeader {
        version,
        manifest_len,
        metadata_sig_len,
        data_offset,
    })
}
