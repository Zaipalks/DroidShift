pub mod ota;
pub mod patcher;
pub mod profiles;

use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::jstring;

#[no_mangle]
pub extern "system" fn Java_com_droidshift_bridge_FwPrepBridge_getProfilesJson(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let list = profiles::get_supported_profiles();
    let json = serde_json::to_string(&list).unwrap_or_else(|_| "[]".to_string());
    env.new_string(json).expect("Couldn't create java string").into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_droidshift_bridge_FwPrepBridge_checkOtaJson(
    mut env: JNIEnv,
    _class: JClass,
    profile_id: JString,
) -> jstring {
    let id_str: String = env
        .get_string(&profile_id)
        .map(|s| s.into())
        .unwrap_or_default();

    let profiles = profiles::get_supported_profiles();
    let result_json = match profiles.into_iter().find(|p| p.id == id_str) {
        Some(profile) => match ota::fetch_latest_ota(&profile) {
            Ok(release) => serde_json::to_string(&release).unwrap_or_else(|_| "{}".into()),
            Err(err) => format!(r#"{{"error":"{}"}}"#, err),
        },
        None => r#"{"error":"Profile not found"}"#.to_string(),
    };

    env.new_string(result_json).expect("Couldn't create java string").into_raw()
}
