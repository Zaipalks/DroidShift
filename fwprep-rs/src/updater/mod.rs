use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppUpdateInfo {
    pub has_update: bool,
    pub latest_id: String,
    pub release_notes: String,
    pub apk_url: String,
}

pub fn check_github_update(current_build_str: &str) -> Result<AppUpdateInfo, String> {
    let current_num: u32 = current_build_str.trim().parse().unwrap_or(0);
    let client = reqwest::blocking::Client::builder()
        .user_agent("DroidShift-App-Updater")
        .build()
        .map_err(|e| e.to_string())?;

    let resp = client.get("https://api.github.com/repos/Zaipalks/DroidShift/releases").send().map_err(|e| e.to_string())?;
    let releases: serde_json::Value = resp.json().map_err(|e| e.to_string())?;
    let latest = releases.get(0).ok_or("No releases")?;

    let title = latest["name"].as_str().unwrap_or("").to_string();
    // Извлекаем число после символа '#' (например из "DroidShift Build #37 (...)")
    let remote_num: u32 = title
        .split('#')
        .nth(1)
        .and_then(|s| s.split_whitespace().next())
        .and_then(|n| n.parse().ok())
        .unwrap_or(0);

    let mut apk_url = String::new();
    if let Some(assets) = latest["assets"].as_array() {
        for asset in assets {
            if asset["name"].as_str().unwrap_or("").ends_with(".apk") {
                apk_url = asset["browser_download_url"].as_str().unwrap_or("").to_string();
                break;
            }
        }
    }

    let has_update = remote_num > current_num && !apk_url.is_empty();

    Ok(AppUpdateInfo {
        has_update,
        latest_id: title,
        release_notes: format!("Текущая сборка: #{} -> Новая сборка: #{}", current_num, remote_num),
        apk_url,
    })
}
