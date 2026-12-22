package com.droidshift.bridge

object FwPrepBridge {
    init {
        System.loadLibrary("fwprep_rs")
    }

    external fun getProfilesJson(): String
    external fun checkOtaJson(profileId: String): String
}
