pub fn route_apdu_hex(apdu_hex: &str) -> String {
    let clean = apdu_hex.trim().to_uppercase();
    if clean.starts_with("00A40400") {
        return "9000".to_string();
    }
    if clean == "00CA0000" {
        return "44524F494453484946549000".to_string();
    }
    "6A82".to_string()
}
