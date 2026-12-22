use std::fs;
use std::path::Path;

/// Список аппаратных служб, которые вызывают bootloop внутри контейнера без доступа к железу
const BLOCKED_HARDWARE_SERVICES: &[&str] = &[
    "vendor.ril-daemon",
    "vendor.qcrild",
    "vendor.camera-provider",
    "vendor.vivo.hardware.camera",
    "vendor.vivo.hardware.v3",
    "vendor.oplus.hardware.camera",
    "vendor.samsung.hardware.camera",
    "vendor.gatekeeper",
    "vendor.keymint",
    "vendor.vibrator",
    "vendor.sensors",
    "vendor.nfc",
    "vendor.bluetooth",
    "vendor.wifi",
    "ueventd",
    "watchdogd",
];

pub fn patch_init_rc_file(file_path: &Path) -> Result<usize, String> {
    let content = fs::read_to_string(file_path)
        .map_err(|e| format!("Failed to read {:?}: {}", file_path, e))?;

    let mut patched_lines = Vec::new();
    let mut disabled_count = 0;

    for line in content.lines() {
        let trimmed = line.trim();
        let should_comment = BLOCKED_HARDWARE_SERVICES
            .iter()
            .any(|srv| trimmed.starts_with(&format!("service {}", srv)) || trimmed.contains(srv));

        if should_comment && !trimmed.starts_with('#') {
            patched_lines.push(format!("# [DroidShift Patched] {}", line));
            disabled_count += 1;
        } else {
            patched_lines.push(line.to_string());
        }
    }

    fs::write(file_path, patched_lines.join("\n"))
        .map_err(|e| format!("Failed to write {:?}: {}", file_path, e))?;

    Ok(disabled_count)
}
