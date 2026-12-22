use crate::profiles::{FirmwareBrand, FirmwareProfile};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OtaRelease {
    pub version: String,
    pub download_url: String,
    pub size_bytes: u64,
    pub note: String,
}

pub fn fetch_latest_ota(profile: &FirmwareProfile) -> Result<OtaRelease, String> {
    match profile.brand {
        FirmwareBrand::GooglePixel => fetch_pixel_direct_zip(&profile.model_code),
        FirmwareBrand::OppoColorOS => Ok(OtaRelease {
            version: format!("ColorOS CN ({})", profile.model_code),
            download_url: "".to_string(),
            size_bytes: 6_500_000_000,
            note: "Откройте https://roms.danielspringer.at/index.php?view=ota в браузере, выберите OP 15 / OPPO (регион CN), скопируйте ссылку на Full OTA (.zip) и вставьте в поле выше (или выберите скачанный ZIP кнопкой ниже).".to_string(),
        }),
        FirmwareBrand::VivoOriginOS => Ok(OtaRelease {
            version: format!("OriginOS CN ({})", profile.model_code),
            download_url: "".to_string(),
            size_bytes: 6_800_000_000,
            note: "Скачайте полный OTA-пакет для Vivo X300 Ultra (V2454A) с https://www.vivo.com.cn/upgrade или 4PDA и выберите файл кнопкой «📂 Выбрать ZIP с телефона».".to_string(),
        }),
        FirmwareBrand::SamsungOneUI => Ok(OtaRelease {
            version: format!("One UI Global ({})", profile.model_code),
            download_url: "".to_string(),
            size_bytes: 7_200_000_000,
            note: "Скачайте архив Samsung SM-S938B (EUX) через Samfw/Bifrost и выберите кнопкой «📂 Выбрать ZIP с телефона».".to_string(),
        }),
    }
}

fn fetch_pixel_direct_zip(codename: &str) -> Result<OtaRelease, String> {
    let client = reqwest::blocking::Client::builder()
        .user_agent("Mozilla/5.0 (Linux; Android 15)")
        .build()
        .map_err(|e| e.to_string())?;

    let html = client
        .get("https://developers.google.com/android/ota")
        .header("Cookie", "devsite_wall_acks=nexus-ota-tos")
        .send()
        .map_err(|e| e.to_string())?
        .text()
        .map_err(|e| e.to_string())?;

    let pattern = format!("{}-ota-", codename);
    let mut latest_url = String::new();
    for part in html.split("href=\"") {
        if let Some(url) = part.split('"').next() {
            if url.contains(&pattern) && url.ends_with(".zip") {
                latest_url = url.to_string();
            }
        }
    }

    if latest_url.is_empty() {
        return Err(format!("ZIP для {} не найден", codename));
    }

    Ok(OtaRelease {
        version: format!("Pixel AOSP ({})", codename),
        download_url: latest_url,
        size_bytes: 2_850_000_000,
        note: "Прямая ссылка на Full OTA получена с Google OTA".to_string(),
    })
}
