package com.droidshift.bridge

object FwPrepBridge {
    init {
        System.loadLibrary("fwprep_rs")
    }

    interface ExtractCallback {
        fun onProgress(status: String)
    }

    external fun getProfilesJson(): String
    external fun checkOtaJson(profileId: String): String
    external fun inspectPayloadJson(payloadPath: String): String
    external fun extractFirmwareZip(zipPath: String, outDir: String, callback: ExtractCallback): String
    external fun prepareSlotRootfs(slotDir: String): String
    external fun transceiveNfcApdu(apduHex: String): String
    external fun checkAppUpdateJson(currentCommit: String): String
}
