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
        FirmwareBrand::OppoColorOS => fetch_ds_api_ota("OnePlus 15", "CN"),
        FirmwareBrand::VivoOriginOS => Ok(OtaRelease {
            version: format!("OriginOS CN ({})", profile.model_code),
            download_url: "".to_string(),
            size_bytes: 6_800_000_000,
            note: "Для Vivo X300 Ultra вставьте прямую ссылку на .zip в поле выше или выберите файл кнопкой «📂 Выбрать ZIP».".to_string(),
        }),
        FirmwareBrand::SamsungOneUI => Ok(OtaRelease {
            version: format!("One UI Global ({})", profile.model_code),
            download_url: "".to_string(),
            size_bytes: 7_200_000_000,
            note: "Для Samsung SM-S938B (EUX) выберите архив через кнопку «📂 Выбрать ZIP».".to_string(),
        }),
    }
}

fn fetch_ds_api_ota(device_name: &str, region: &str) -> Result<OtaRelease, String> {
    let client = reqwest::blocking::Client::builder()
        .user_agent("DroidShift-OTA-Client/1.0")
        .build()
        .map_err(|e| e.to_string())?;

    let url = format!("https://roms.danielspringer.at/api.php?action=ota&device={}&region={}", device_name.replace(" ", "%20"), region);
    let resp = client.get(&url).send().map_err(|e| format!("API error: {}", e))?;
    let text = resp.text().map_err(|e| e.to_string())?;

    // Ищем первую прямую .zip ссылку на официальный пакет в JSON-ответе API
    let mut found_zip = String::new();
    for part in text.split('"') {
        if part.starts_with("http") && part.ends_with(".zip") {
            found_zip = part.replace(r"\/", "/");
            break;
        }
    }

    if !found_zip.is_empty() {
        Ok(OtaRelease {
            version: format!("ColorOS CN ({} / {})", device_name, region),
            download_url: found_zip,
            size_bytes: 6_500_000_000,
            note: "Прямая ссылка на китайскую Full OTA получена из архива!".to_string(),
        })
    } else {
        Ok(OtaRelease {
            version: format!("ColorOS CN ({})", device_name),
            download_url: "".to_string(),
            size_bytes: 0,
            note: format!("Ответ API архива: {}", text.chars().take(300).collect::<String>()),
        })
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
