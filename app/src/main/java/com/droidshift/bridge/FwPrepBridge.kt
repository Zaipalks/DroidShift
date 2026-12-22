package com.droidshift.bridge

object FwPrepBridge {
    init {
        System.loadLibrary("fwprep_rs")
    }

    external fun getProfilesJson(): String
    external fun checkOtaJson(profileId: String): String
    external fun extractFirmwareZip(zipPath: String, outDir: String): String
    external fun transceiveNfcApdu(apduHex: String): String
    external fun checkAppUpdateJson(currentCommit: String): String
}
