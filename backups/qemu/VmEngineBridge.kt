package com.droidshift.bridge

import android.view.Surface

object VmEngineBridge {
    init {
        System.loadLibrary("droidshift_vm")
    }

    external fun nativeBootContainer(rootfsPath: String, surface: Surface): String
    external fun nativeProbeHypervisor(): String
    external fun nativeDrawVmPlaceholderFrame(surface: Surface, statusText: String): Boolean
}
