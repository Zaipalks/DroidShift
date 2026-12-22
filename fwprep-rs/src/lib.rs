pub mod profiles;

use jni::JNIEnv;
use jni::objects::JClass;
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
