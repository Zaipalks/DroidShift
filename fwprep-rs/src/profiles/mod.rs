use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub enum FirmwareBrand {
    GooglePixel,
    VivoOriginOS,
    OppoColorOS,
    SamsungOneUI,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FirmwareProfile {
    pub id: String,
    pub name: String,
    pub brand: FirmwareBrand,
    pub model_code: String,
    pub region: String,
    pub required_partitions: Vec<String>,
}

pub fn get_supported_profiles() -> Vec<FirmwareProfile> {
    vec![
        FirmwareProfile {
            id: "pixel_9_pro".to_string(),
            name: "Google Pixel (AOSP Global)".to_string(),
            brand: FirmwareBrand::GooglePixel,
            model_code: "caiman".to_string(),
            region: "GLOBAL".to_string(),
            required_partitions: vec!["system".into(), "vendor".into(), "product".into(), "system_ext".into()],
        },
        FirmwareProfile {
            id: "vivo_x300_ultra_cn".to_string(),
            name: "Vivo X300 Ultra (OriginOS CN)".to_string(),
            brand: FirmwareBrand::VivoOriginOS,
            model_code: "V2454A".to_string(),
            region: "CN".to_string(),
            required_partitions: vec!["system".into(), "vendor".into(), "product".into(), "system_ext".into(), "odm".into()],
        },
        FirmwareProfile {
            id: "oneplus_coloros_cn".to_string(),
            name: "ColorOS China (OPPO/OnePlus)".to_string(),
            brand: FirmwareBrand::OppoColorOS,
            model_code: "PJZ110".to_string(),
            region: "CN".to_string(),
            required_partitions: vec![
                "system".into(), "vendor".into(), "product".into(), "system_ext".into(), "odm".into(),
                "my_product".into(), "my_stock".into(), "my_heytap".into(), "my_region".into()
            ],
        },
        FirmwareProfile {
            id: "samsung_s25_ultra_global".to_string(),
            name: "Samsung Galaxy (One UI Global)".to_string(),
            brand: FirmwareBrand::SamsungOneUI,
            model_code: "SM-S938B".to_string(),
            region: "EUX".to_string(),
            required_partitions: vec![
                "system".into(), "vendor".into(), "product".into(),
                "system_ext".into(), "odm".into(), "optics".into(), "prism".into()
            ],
        },
    ]
}
