use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppUpdateInfo {
    pub has_update: bool,
    pub latest_id: String,
    pub release_notes: String,
    pub apk_url: String,
}

pub fn check_github_update(current_build_id: &str) -> Result<AppUpdateInfo, String> {
    let client = reqwest::blocking::Client::builder()
        .user_agent("DroidShift-App-Updater")
        .build()
        .map_err(|e| e.to_string())?;

    let api_url = format!("https://api.{}.{}/repos/Zaipalks/DroidShift/releases/latest", "github", "com");
    let resp = client
        .get(&api_url)
        .send()
        .map_err(|e| format!("GitHub API error: {}", e))?;

    let json: serde_json::Value = resp.json().map_err(|e| e.to_string())?;

    let target_commit = json["target_commitish"]
        .as_str()
        .unwrap_or("")
        .chars()
        .take(7)
        .collect::<String>();

    let body = json["body"].as_str().unwrap_or("Новая сборка DroidShift").to_string();

    let mut apk_url = String::new();
    if let Some(assets) = json["assets"].as_array() {
        for asset in assets {
            if let Some(name) = asset["name"].as_str() {
                if name.ends_with(".apk") {
                    apk_url = asset["browser_download_url"].as_str().unwrap_or("").to_string();
                    break;
                }
            }
        }
    }

    let has_update = !target_commit.is_empty()
        && !current_build_id.is_empty()
        && target_commit != current_build_id
        && !apk_url.is_empty();

    Ok(AppUpdateInfo {
        has_update,
        latest_id: target_commit,
        release_notes: body,
        apk_url,
    })
}
