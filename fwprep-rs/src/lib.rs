pub mod dumper;
pub mod nfc;
pub mod ota;
pub mod patcher;
pub mod profiles;
pub mod updater;

use jni::JNIEnv;
use jni::objects::{JClass, JObject, JString, JValue};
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
    let id_str: String = env.get_string(&profile_id).map(|s| s.into()).unwrap_or_default();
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

#[no_mangle]
pub extern "system" fn Java_com_droidshift_bridge_FwPrepBridge_extractFirmwareZip(
    mut env: JNIEnv,
    _class: JClass,
    zip_path: JString,
    out_dir: JString,
    callback: JObject,
) -> jstring {
    let z_str: String = env.get_string(&zip_path).map(|s| s.into()).unwrap_or_default();
    let o_str: String = env.get_string(&out_dir).map(|s| s.into()).unwrap_or_default();

    let res = match dumper::extract_firmware_zip(&z_str, &o_str, |msg| {
        if let Ok(jmsg) = env.new_string(msg) {
            let _ = env.call_method(
                &callback,
                "onProgress",
                "(Ljava/lang/String;)V",
                &[JValue::Object(&jmsg)],
            );
        }
    }) {
        Ok(msg) => msg,
        Err(err) => format!("Ошибка распаковки: {}", err),
    };

    env.new_string(res).expect("Couldn't create java string").into_raw()
}

#[no_mangle]
#[no_mangle]
pub extern "system" fn Java_com_droidshift_bridge_FwPrepBridge_prepareSlotRootfs(
    mut env: JNIEnv,
    _class: JClass,
    slot_dir: JString,
) -> jstring {
    let dir_str: String = env.get_string(&slot_dir).map(|s| s.into()).unwrap_or_default();
    let res = match dumper::fs_extract::prepare_rootfs_structure(&dir_str) {
        Ok(msg) => msg,
        Err(err) => format!("Ошибка ФС: {}", err),
    };
    env.new_string(res).expect("Couldn't create java string").into_raw()
}

pub extern "system" fn Java_com_droidshift_bridge_FwPrepBridge_transceiveNfcApdu(
    mut env: JNIEnv,
    _class: JClass,
    apdu_hex: JString,
) -> jstring {
    let hex_str: String = env.get_string(&apdu_hex).map(|s| s.into()).unwrap_or_default();
    let response_hex = nfc::route_apdu_hex(&hex_str);
    env.new_string(response_hex).expect("Couldn't create java string").into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_droidshift_bridge_FwPrepBridge_checkAppUpdateJson(
    mut env: JNIEnv,
    _class: JClass,
    current_commit: JString,
) -> jstring {
    let commit_str: String = env.get_string(&current_commit).map(|s| s.into()).unwrap_or_default();
    let result_json = match updater::check_github_update(&commit_str) {
        Ok(info) => serde_json::to_string(&info).unwrap_or_else(|_| "{}".into()),
        Err(err) => format!(r#"{{"error":"{}"}}"#, err),
    };
    env.new_string(result_json).expect("Couldn't create java string").into_raw()
}


#[no_mangle]
pub extern "system" fn Java_com_droidshift_bridge_FwPrepBridge_inspectPayloadJson(
    mut env: JNIEnv,
    _class: JClass,
    payload_path: JString,
) -> jstring {
    let path: String = env.get_string(&payload_path)
        .map(|s| s.into())
        .unwrap_or_default();

    let result = match dumper::payload::inspect_payload(&path) {
        Ok(report) => serde_json::to_string(&report)
            .unwrap_or_else(|e| format!(r#"{{"error":"{}"}}"#, e)),
        Err(error) => serde_json::json!({"error": error}).to_string(),
    };

    env.new_string(result)
        .expect("JNI string allocation failed")
        .into_raw()
}
