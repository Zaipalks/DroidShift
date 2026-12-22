use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppUpdateInfo {
    pub has_update: bool,
    pub latest_id: String,
    pub release_notes: String,
    pub apk_url: String,
}

pub fn check_github_update(current_build_ts: &str) -> Result<AppUpdateInfo, String> {
    let client = reqwest::blocking::Client::builder()
        .user_agent("DroidShift-App-Updater")
        .build()
        .map_err(|e| e.to_string())?;

    let resp = client
        .get("https://api.github.com/repos/Zaipalks/DroidShift/releases")
        .send()
        .map_err(|e| format!("GitHub API error: {}", e))?;

    let releases: serde_json::Value = resp.json().map_err(|e| e.to_string())?;
    let latest = releases.get(0).ok_or("No releases found")?;

    let body = latest["body"].as_str().unwrap_or("Новая сборка DroidShift").to_string();

    let mut apk_url = String::new();
    let mut updated_at = String::new();

    if let Some(assets) = latest["assets"].as_array() {
        for asset in assets {
            if let Some(name) = asset["name"].as_str() {
                if name.ends_with(".apk") {
                    apk_url = asset["browser_download_url"].as_str().unwrap_or("").to_string();
                    updated_at = asset["updated_at"].as_str().unwrap_or("").to_string();
                    break;
                }
            }
        }
    }

    // Сравниваем ISO-время обновления APK на GitHub с временем компиляции текущего приложения
    let has_update = !updated_at.is_empty()
        && !current_build_ts.is_empty()
        && updated_at.as_str() > current_build_ts
        && !apk_url.is_empty();

    Ok(AppUpdateInfo {
        has_update,
        latest_id: updated_at,
        release_notes: body,
        apk_url,
    })
}
