use super::proto::DeltaArchiveManifest;
use bzip2::read::BzDecoder;
use prost::Message;
use std::fs::{File, OpenOptions};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::Path;
use xz2::read::XzDecoder;
use zstd::stream::read::Decoder as ZstdDecoder;

// Коды операций Google OTA payload.bin
const OP_REPLACE: i32 = 0;
const OP_REPLACE_BZ: i32 = 1;
const OP_ZERO: i32 = 6;
const OP_REPLACE_XZ: i32 = 8;
const OP_REPLACE_ZSTD: i32 = 14;

pub fn unpack_payload_partitions(payload_path: &str, out_dir: &str) -> Result<String, String> {
    let mut f = File::open(payload_path).map_err(|e| format!("Ошибка открытия payload.bin: {}", e))?;

    let mut magic = [0u8; 4];
    f.read_exact(&mut magic).map_err(|e| e.to_string())?;
    if &magic != b"CrAU" {
        return Err("Неверная сигнатура CrAU в payload.bin".into());
    }

    let mut buf8 = [0u8; 8];
    f.read_exact(&mut buf8).map_err(|e| e.to_string())?;
    let version = u64::from_be_bytes(buf8);

    f.read_exact(&mut buf8).map_err(|e| e.to_string())?;
    let manifest_len = u64::from_be_bytes(buf8) as usize;

    let mut metadata_sig_len = 0u64;
    if version >= 2 {
        let mut buf4 = [0u8; 4];
        f.read_exact(&mut buf4).map_err(|e| e.to_string())?;
        metadata_sig_len = u32::from_be_bytes(buf4) as u64;
    }

    let mut manifest_bytes = vec![0u8; manifest_len];
    f.read_exact(&mut manifest_bytes).map_err(|e| e.to_string())?;

    let data_offset = f.stream_position().map_err(|e| e.to_string())? + metadata_sig_len;
    let manifest = DeltaArchiveManifest::decode(&manifest_bytes[..])
        .map_err(|e| format!("Ошибка декодирования Protobuf: {}", e))?;

    let block_size = manifest.block_size.unwrap_or(4096) as u64;
    let target_parts = ["system", "vendor", "product", "system_ext", "odm"];
    let mut extracted_names = Vec::new();

    for part in &manifest.partitions {
        if !target_parts.contains(&part.partition_name.as_str()) {
            continue;
        }

        let img_path = Path::new(out_dir).join(format!("{}.img", part.partition_name));
        let mut out_img = OpenOptions::new()
            .create(true)
            .write(true)
            .truncate(true)
            .open(&img_path)
            .map_err(|e| e.to_string())?;

        for op in &part.operations {
            let dst = match op.dst_extents.first() {
                Some(ext) => ext,
                None => continue,
            };
            let dst_offset = dst.start_block.unwrap_or(0) * block_size;
            let dst_len = (dst.num_blocks.unwrap_or(0) * block_size) as usize;
            out_img.seek(SeekFrom::Start(dst_offset)).map_err(|e| e.to_string())?;

            if op.r#type == OP_ZERO {
                let zeros = vec![0u8; dst_len];
                out_img.write_all(&zeros).map_err(|e| e.to_string())?;
                continue;
            }

            let src_offset = data_offset + op.data_offset.unwrap_or(0);
            let src_len = op.data_length.unwrap_or(0) as usize;
            f.seek(SeekFrom::Start(src_offset)).map_err(|e| e.to_string())?;

            let mut compressed = vec![0u8; src_len];
            f.read_exact(&mut compressed).map_err(|e| e.to_string())?;

            let mut decompressed = Vec::with_capacity(dst_len);
            match op.r#type {
                OP_REPLACE => decompressed = compressed,
                OP_REPLACE_XZ => {
                    let mut dec = XzDecoder::new(&compressed[..]);
                    dec.read_to_end(&mut decompressed).map_err(|e| format!("XZ err: {}", e))?;
                }
                OP_REPLACE_BZ => {
                    let mut dec = BzDecoder::new(&compressed[..]);
                    dec.read_to_end(&mut decompressed).map_err(|e| format!("BZ2 err: {}", e))?;
                }
                OP_REPLACE_ZSTD => {
                    let mut dec = ZstdDecoder::new(&compressed[..]).map_err(|e| e.to_string())?;
                    dec.read_to_end(&mut decompressed).map_err(|e| format!("ZSTD err: {}", e))?;
                }
                _ => {}
            }

            if !decompressed.is_empty() {
                out_img.write_all(&decompressed).map_err(|e| e.to_string())?;
            }
        }
        extracted_names.push(format!("{}.img", part.partition_name));
    }

    Ok(format!("Распакованы разделы: {}", extracted_names.join(", ")))
}
