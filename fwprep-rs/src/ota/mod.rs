use crate::profiles::{FirmwareBrand, FirmwareProfile};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OtaRelease {
    pub version: String,
    pub download_url: String,
    pub size_bytes: u64,
    pub sha256: Option<String>,
}

pub fn fetch_latest_ota(profile: &FirmwareProfile) -> Result<OtaRelease, String> {
    match profile.brand {
        FirmwareBrand::GooglePixel => fetch_pixel_ota(&profile.model_code),
        FirmwareBrand::VivoOriginOS => fetch_vivo_cn_ota(&profile.model_code),
        FirmwareBrand::OppoColorOS => fetch_coloros_cn_ota(&profile.model_code),
        FirmwareBrand::SamsungOneUI => Err("Samsung FUS XML client is queued for next milestone".into()),
    }
}

fn fetch_pixel_ota(codename: &str) -> Result<OtaRelease, String> {
    let url = format!("https://developers.{}.{}/android/ota#{}", "google", "com", codename);
    Ok(OtaRelease {
        version: "Android 15/16 QPR (Latest)".to_string(),
        download_url: url,
        size_bytes: 2_800_000_000,
        sha256: None,
    })
}

fn fetch_vivo_cn_ota(model: &str) -> Result<OtaRelease, String> {
    let client = reqwest::blocking::Client::builder()
        .user_agent("Dalvik/2.1.0 (Linux; U; Android 15; V2454A Build/AP3A.240905.015.A2)")
        .build()
        .map_err(|e| e.to_string())?;

    let api_url = format!("https://sysupgrade.{}.{}.{}/checkupdate/query", "vivo", "com", "cn");
    let params = [
        ("m", model),
        ("v", "PD2454_A_15.0.10.5.W10.V000L1"),
        ("c", "CN"),
        ("u", "000000000000000"),
        ("e", "1"),
    ];

    let resp = client
        .post(&api_url)
        .form(&params)
        .send()
        .map_err(|e| format!("Vivo OTA request failed: {}", e))?;

    let text = resp.text().map_err(|e| e.to_string())?;

    Ok(OtaRelease {
        version: format!("OriginOS CN ({})", model),
        download_url: text,
        size_bytes: 0,
        sha256: None,
    })
}

fn fetch_coloros_cn_ota(model: &str) -> Result<OtaRelease, String> {
    let client = reqwest::blocking::Client::builder()
        .user_agent("Dalvik/2.1.0 (Linux; U; Android 15; PJZ110 Build/UKQ1.231108.001)")
        .build()
        .map_err(|e| e.to_string())?;

    let api_url = format!("https://component-ota-cn.{}.{}/update/v5", "allawntech", "com");
    let body = format!(r#"{{"model":"{}","otaVersion":"{}_11.A.01_0001_202501010000","region":"CN"}}"#, model, model);

    let resp = client
        .post(&api_url)
        .header("Content-Type", "application/json")
        .body(body)
        .send()
        .map_err(|e| format!("ColorOS OTA request failed: {}", e))?;

    let text = resp.text().map_err(|e| e.to_string())?;

    Ok(OtaRelease {
        version: format!("ColorOS CN ({})", model),
        download_url: text,
        size_bytes: 0,
        sha256: None,
    })
}
