use super::proto::DeltaArchiveManifest;
use bzip2::read::BzDecoder;
use prost::Message;
use std::fs::{File, OpenOptions};
use std::io::{BufReader, BufWriter, Read, Seek, SeekFrom, Write};
use std::path::Path;
use xz2::read::XzDecoder;
use zstd::stream::read::Decoder as ZstdDecoder;

const OP_REPLACE: i32 = 0;
const OP_REPLACE_BZ: i32 = 1;
const OP_ZERO: i32 = 6;
const OP_REPLACE_XZ: i32 = 8;
const OP_REPLACE_ZSTD: i32 = 14;

pub fn unpack_payload_partitions<F>(payload_path: &str, out_dir: &str, mut on_progress: F) -> Result<String, String>
where
    F: FnMut(&str),
{
    on_progress("🔍 Чтение заголовка CrAU в payload.bin...");
    let file = File::open(payload_path).map_err(|e| format!("Ошибка открытия payload.bin: {}", e))?;
    let mut f = BufReader::with_capacity(1024 * 1024, file);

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

        let total_ops = part.operations.len();
        on_progress(&format!("⚙️ Распаковка раздела {}.img (0 / {} блоков)...", part.partition_name, total_ops));

        let img_path = Path::new(out_dir).join(format!("{}.img", part.partition_name));
        let raw_img = OpenOptions::new()
            .create(true)
            .write(true)
            .truncate(true)
            .open(&img_path)
            .map_err(|e| e.to_string())?;
        let mut out_img = BufWriter::with_capacity(1024 * 1024, raw_img);

        for (idx, op) in part.operations.iter().enumerate() {
            if idx % 150 == 0 {
                let pct = if total_ops > 0 { (idx * 100) / total_ops } else { 0 };
                on_progress(&format!("⚙️ Раздел {}.img: {}% ({}/{} блоков)", part.partition_name, pct, idx, total_ops));
            }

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

            match op.r#type {
                OP_REPLACE => {
                    out_img.write_all(&compressed).map_err(|e| e.to_string())?;
                }
                OP_REPLACE_XZ => {
                    let mut dec = XzDecoder::new(&compressed[..]);
                    std::io::copy(&mut dec, &mut out_img).map_err(|e| format!("XZ err: {}", e))?;
                }
                OP_REPLACE_BZ => {
                    let mut dec = BzDecoder::new(&compressed[..]);
                    std::io::copy(&mut dec, &mut out_img).map_err(|e| format!("BZ2 err: {}", e))?;
                }
                OP_REPLACE_ZSTD => {
                    let mut dec = ZstdDecoder::new(&compressed[..]).map_err(|e| e.to_string())?;
                    std::io::copy(&mut dec, &mut out_img).map_err(|e| format!("ZSTD err: {}", e))?;
                }
                _ => {}
            }
        }
        out_img.flush().map_err(|e| e.to_string())?;
        extracted_names.push(format!("{}.img", part.partition_name));
    }

    Ok(format!("✅ Готово! Извлечены разделы: {}", extracted_names.join(", ")))
}
