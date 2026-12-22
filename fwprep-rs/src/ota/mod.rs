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
        FirmwareBrand::OppoColorOS => fetch_coloros_cn_ota(&profile.model_code),
        FirmwareBrand::SamsungOneUI => fetch_samsung_chc_ota(&profile.model_code),
        FirmwareBrand::VivoOriginOS => fetch_vivo_cn_portal(&profile.model_code),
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

fn fetch_coloros_cn_ota(model: &str) -> Result<OtaRelease, String> {
    let client = reqwest::blocking::Client::builder()
        .user_agent("Dalvik/2.1.0 (Linux; U; Android 15; PJZ110 Build/UKQ1.231108.001)")
        .build()
        .map_err(|e| e.to_string())?;

    let payload = serde_json::json!({
        "model": model,
        "otaVersion": format!("{}_11.A.01_0001_202501010000", model),
        "region": "CN",
        "nvCarrier": "10010111",
        "mode": "0"
    });

    let resp = client
        .post("https://component-ota-cn.allawntech.com/update/v5")
        .header("language", "zh-CN")
        .header("romVersion", format!("{}_11.A.01", model))
        .header("androidVersion", "Android15")
        .header("colorOSVersion", "ColorOS15.0.0")
        .header("model", model)
        .json(&payload)
        .send()
        .map_err(|e| e.to_string())?;

    let text = resp.text().map_err(|e| e.to_string())?;
    Ok(OtaRelease {
        version: format!("ColorOS CN OTA ({})", model),
        download_url: "".to_string(),
        size_bytes: 0,
        note: format!("Ответ OTA-шлюза ColorOS CN: {}", text),
    })
}

fn fetch_samsung_chc_ota(model: &str) -> Result<OtaRelease, String> {
    let client = reqwest::blocking::Client::builder()
        .user_agent("Kies2.0_FUS")
        .build()
        .map_err(|e| e.to_string())?;

    let xml_url = format!("https://fota-cloud-dn.ospserver.net/firmware/CHC/{}/version.xml", model);
    let xml = client
        .get(&xml_url)
        .send()
        .map_err(|e| format!("Samsung FOTA error: {}", e))?
        .text()
        .map_err(|e| e.to_string())?;

    let latest_fw = xml
        .split("<latest")
        .nth(1)
        .and_then(|s| s.split('>').nth(1))
        .and_then(|s| s.split('<').next())
        .unwrap_or("Не найдено")
        .to_string();

    Ok(OtaRelease {
        version: format!("Samsung One UI CHC ({})", model),
        download_url: "".to_string(),
        size_bytes: 0,
        note: format!("Актуальная китайская сборка на сервере Samsung FOTA: {}", latest_fw),
    })
}

fn fetch_vivo_cn_portal(model: &str) -> Result<OtaRelease, String> {
    Ok(OtaRelease {
        version: format!("Vivo OriginOS CN ({})", model),
        download_url: "".to_string(),
        size_bytes: 0,
        note: "Для Vivo X300 Ultra (V2454A) используйте прямую ссылку на полный OTA-пакет (.zip) в поле ввода выше.".to_string(),
    })
}
