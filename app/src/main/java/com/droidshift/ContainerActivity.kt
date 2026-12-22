package com.droidshift

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.droidshift.bridge.FwPrepBridge
import com.droidshift.bridge.VmEngineBridge
import java.io.File
import java.util.zip.ZipFile
import kotlin.concurrent.thread

class ContainerActivity : AppCompatActivity(), SurfaceHolder.Callback {
    private lateinit var bootLog: TextView
    private var romPath: String = ""
    private var romName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        romPath = intent.getStringExtra("rom_path") ?: ""
        romName = intent.getStringExtra("rom_name") ?: "Guest OS"

        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val surfaceView = SurfaceView(this).apply { holder.addCallback(this@ContainerActivity) }
        frame.addView(surfaceView)

        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 130, 48, 48)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBar.addView(TextView(this).apply {
            text = "DroidShift VM • $romName"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        topBar.addView(Button(this).apply {
            text = "✖ Выйти"
            textSize = 12f
            setOnClickListener { finish() }
        })
        overlay.addView(topBar)

        bootLog = TextView(this).apply {
            text = "Инициализация графического буфера SurfaceView..."
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, 32, 0, 0)
        }
        overlay.addView(bootLog)
        frame.addView(overlay)
        setContentView(frame)
    }

    private fun extractPayloadFromApex(apexFile: File, outImg: File): Boolean {
        ZipFile(apexFile).use { zip ->
            val payloadEntry = zip.getEntry("apex_payload.img")
            if (payloadEntry != null) {
                zip.getInputStream(payloadEntry).use { input ->
                    outImg.outputStream().use { output -> input.copyTo(output) }
                }
                return true
            }
            val origEntry = zip.getEntry("original_apex")
            if (origEntry != null) {
                val tmpOrig = File(cacheDir, "tmp_orig.apex")
                zip.getInputStream(origEntry).use { input ->
                    tmpOrig.outputStream().use { output -> input.copyTo(output) }
                }
                val ok = extractPayloadFromApex(tmpOrig, outImg)
                tmpOrig.delete()
                return ok
            }
        }
        return false
    }

    private fun extractCoreApex(rootDir: File, extractorBin: File, log: StringBuilder) {
        val apexSrcDir = File(rootDir, "system/apex")
        val apexDstDir = File(rootDir, "apex").apply { mkdirs() }
        if (!apexSrcDir.exists()) return

        val targets = listOf(
            "com.android.runtime",
            "com.android.art",
            "com.android.i18n",
            "com.android.conscrypt",
            "com.android.os.statsd",
            "com.android.media"
        )
        val files = apexSrcDir.listFiles() ?: return

        for (prefix in targets) {
            val dst = File(apexDstDir, prefix)
            if (dst.exists() && (dst.list()?.isNotEmpty() == true)) continue

            val apexFile = files.firstOrNull {
                it.name.startsWith(prefix) && (it.name.endsWith(".apex") || it.name.endsWith(".capex"))
            } ?: continue

            runOnUiThread { bootLog.text = "📦 Распаковка APEX: ${apexFile.name}..." }
            try {
                val tmpImg = File(cacheDir, "${prefix}_payload.img")
                if (extractPayloadFromApex(apexFile, tmpImg) && tmpImg.exists()) {
                    dst.mkdirs()
                    val proc = ProcessBuilder(
                        extractorBin.absolutePath,
                        "--extract=${dst.absolutePath}",
                        "--overwrite",
                        tmpImg.absolutePath
                    ).redirectErrorStream(true).start()
                    val code = proc.waitFor()
                    tmpImg.delete()
                    log.append("• APEX $prefix: exit=$code\n")
                }
            } catch (e: Exception) {
                log.append("• APEX $prefix err: ${e.message}\n")
            }
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val w = holder.surfaceFrame.width()
        val h = holder.surfaceFrame.height()
        bootLog.text = "[OK] SurfaceView (${w}x${h})\n[RUN] Проверка rootfs..."

        thread {
            val fsReport = FwPrepBridge.prepareSlotRootfs(romPath)
            val rootDir = File(romPath, "root").apply { mkdirs() }
            val extractorBin = File(applicationInfo.nativeLibraryDir, "libextract_erofs.so")
            val extractDetails = StringBuilder()

            val partitions = listOf("system", "vendor", "product", "system_ext", "odm")
            for (part in partitions) {
                val imgFile = File(romPath, "$part.img")
                if (!imgFile.exists()) continue

                val targetOut = if (part == "system") rootDir else File(rootDir, part)
                val checkFile = if (part == "system") File(rootDir, "system/build.prop") else targetOut
                val alreadyDone = if (part == "system") checkFile.exists() else (targetOut.exists() && (targetOut.list()?.size ?: 0) > 2)
                if (alreadyDone) continue

                if (part != "system") {
                    if (targetOut.exists()) targetOut.deleteRecursively()
                    targetOut.mkdirs()
                }

                runOnUiThread {
                    bootLog.text = "⚙️ Распаковка EROFS: $part.img -> ${targetOut.name}/..."
                }

                if (extractorBin.exists()) {
                    try {
                        val pb = ProcessBuilder(
                            extractorBin.absolutePath,
                            "--extract=${targetOut.absolutePath}",
                            "--overwrite",
                            imgFile.absolutePath
                        ).redirectErrorStream(true)
                        val proc = pb.start()
                        val outText = proc.inputStream.bufferedReader().readText().trim()
                        val code = proc.waitFor()
                        extractDetails.append("• $part: exit=$code (${outText.lines().lastOrNull() ?: ""})\n")
                    } catch (e: Exception) {
                        extractDetails.append("• $part: EXC=${e.message}\n")
                    }
                }
            }

            extractCoreApex(rootDir, extractorBin, extractDetails)

            val vmStatus = VmEngineBridge.nativeBootContainer(rootDir.absolutePath, holder.surface)
            runOnUiThread {
                bootLog.text = """
                    [OK] Дисплей: ${w}x${h}
                    $fsReport
                    [EROFS / APEX]:
                    $extractDetails
                    [C++ ENGINE]:
                    $vmStatus
                """.trimIndent()
            }
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) {}
}
