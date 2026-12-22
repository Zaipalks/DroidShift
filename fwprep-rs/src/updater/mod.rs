use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppUpdateInfo {
    pub has_update: bool,
    pub latest_id: String,
    pub release_notes: String,
    pub apk_url: String,
}

pub fn check_github_update(current_sha: &str) -> Result<AppUpdateInfo, String> {
    let client = reqwest::blocking::Client::builder()
        .user_agent("DroidShift-App-Updater")
        .build()
        .map_err(|e| e.to_string())?;

    let resp = client.get("https://api.github.com/repos/Zaipalks/DroidShift/releases").send().map_err(|e| e.to_string())?;
    let releases: serde_json::Value = resp.json().map_err(|e| e.to_string())?;
    let latest = releases.get(0).ok_or("No releases")?;

    let body = latest["body"].as_str().unwrap_or("").to_string();
    let mut apk_url = String::new();
    if let Some(assets) = latest["assets"].as_array() {
        for asset in assets {
            if asset["name"].as_str().unwrap_or("").ends_with(".apk") {
                apk_url = asset["browser_download_url"].as_str().unwrap_or("").to_string();
                break;
            }
        }
    }

    // Если в описании релиза есть наш текущий 7-значный SHA — обновление НЕ требуется
    let is_same = !current_sha.is_empty() && body.contains(current_sha);
    let has_update = !is_same && body.contains("Сборка коммита:") && !apk_url.is_empty();

    Ok(AppUpdateInfo {
        has_update,
        latest_id: body.clone(),
        release_notes: "Доступна новая сборка DroidShift на GitHub.".to_string(),
        apk_url,
    })
}
