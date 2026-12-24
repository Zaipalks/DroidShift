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
    @Volatile private var isRunning = false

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
            setOnClickListener {
                isRunning = false
                finish()
            }
        })
        overlay.addView(topBar)

        bootLog = TextView(this).apply {
            text = "Инициализация графического буфера SurfaceView..."
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, 24, 0, 0)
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

    private fun extractAllApex(rootDir: File, extractorBin: File, log: StringBuilder) {
        val apexSrcDirs = listOf(
            File(rootDir, "system/apex"),
            File(rootDir, "system_ext/apex"),
            File(rootDir, "product/apex")
        )
        val apexDstDir = File(rootDir, "apex").apply { mkdirs() }
        var count = 0

        for (srcDir in apexSrcDirs) {
            val files = srcDir.listFiles() ?: continue
            for (apexFile in files) {
                if (!apexFile.name.endsWith(".apex") && !apexFile.name.endsWith(".capex")) continue
                val cleanName = apexFile.name
                    .removeSuffix(".capex")
                    .removeSuffix(".apex")
                    .substringBefore("@")
                    .substringBefore("_compressed")
                val dst = File(apexDstDir, cleanName)
                if (dst.exists() && (dst.list()?.isNotEmpty() == true)) continue

                runOnUiThread { bootLog.text = "📦 Распаковка APEX ($cleanName)..." }
                try {
                    val tmpImg = File(cacheDir, "apex_tmp.img")
                    if (tmpImg.exists()) tmpImg.delete()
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
                        if (code == 0) count++
                    }
                } catch (_: Exception) {}
            }
        }
        if (count > 0) log.append("• Распаковано APEX-модулей: $count\n")
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        isRunning = true
        val w = holder.surfaceFrame.width()
        val h = holder.surfaceFrame.height()
        bootLog.text = "[OK] SurfaceView (${w}x${h})\n[RUN] Проверка rootfs..."

        thread {
            val fsReport = FwPrepBridge.prepareSlotRootfs(romPath)
            val rootDir = File(romPath, "root").apply { mkdirs() }
            val extractDetails = StringBuilder()
              val extractorBin = File(applicationInfo.nativeLibraryDir, "libextract_erofs.so")
              extractDetails.append("[EXTRACTOR] exists=${extractorBin.exists()} size=${if (extractorBin.exists()) extractorBin.length() else 0}\n")
            
            val partitions = listOf("system", "vendor", "product", "system_ext", "odm")
            for (part in partitions) {
                val imgFile = File(romPath, "$part.img")
                if (!imgFile.exists()) continue

                val targetOut = if (part == "system") rootDir else File(rootDir, part)
                val checkFile = if (part == "system") File(rootDir, "system/build.prop") else targetOut
                val alreadyDone = if (part == "system") checkFile.exists() else (targetOut.exists() && (targetOut.list()?.size ?: 0) > 2)
                if (alreadyDone) {
                    val cnt = targetOut.walkTopDown().count()
                    extractDetails.append("• $part: SKIP (alreadyDone, entries=$cnt)\n")
                    continue
                }

                if (part != "system") {
                    if (targetOut.exists()) targetOut.deleteRecursively()
                    targetOut.mkdirs()
                }

                runOnUiThread {
                    bootLog.text = "⚙️ Распаковка EROFS: $part.img -> ${targetOut.name}/..."
                }

                if (!extractorBin.exists()) {
                    extractDetails.append("• $part: MISSING_BIN (${extractorBin.name})\n")
                } else {
                    try {
                        fun runExtractor(args: List<String>): Pair<Int, String> {
                            val cmd = listOf(extractorBin.absolutePath) + args + listOf(imgFile.absolutePath)
                            val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
                            val out = proc.inputStream.bufferedReader().readText().trim()
                            return proc.waitFor() to out
                        }

                        var (code, outText) = runExtractor(
                            listOf("--extract=${targetOut.absolutePath}", "--overwrite")
                        )
                        if (code != 0) {
                            val (code2, out2) = runExtractor(listOf("--extract=${targetOut.absolutePath}"))
                            if (code2 == 0 || out2.isNotEmpty()) {
                                code = code2
                                outText = out2
                            }
                        }
                        val outCount = targetOut.walkTopDown().count()
                        val lastLine = outText.lines().lastOrNull()?.take(80) ?: ""
                        extractDetails.append("• $part: exit=$code files=$outCount ($lastLine)\n")
                    } catch (e: Exception) {
                        extractDetails.append("• $part: EXC=${e.message}\n")
                    }
                }
            }

            extractAllApex(rootDir, extractorBin, extractDetails)

              val hvReport = try { VmEngineBridge.nativeProbeHypervisor() } catch (e: Throwable) { "ERR:${e.message}" }
              val engineMode = if (hvReport.contains("KVM=READY")) "VM (KVM)" else "PRoot Inspector (TCG/VM planned)"
              val summaryFile = File(rootDir, "prep_summary.txt")
              summaryFile.writeText(
                  buildString {
                      appendLine("[ENGINE] $engineMode")
                      appendLine("[HYPERVISOR] $hvReport")
                      appendLine("[FS_REPORT] $fsReport")
                      append(extractDetails.toString())
                  }
              )
              val requestedEngineMode = intent.getStringExtra("engine_mode") ?: "proot"
              val useVmFrameMode = requestedEngineMode == "vm_frame"
              val vmStatus = if (useVmFrameMode) {
                  val drawn = try {
                      VmEngineBridge.nativeDrawVmPlaceholderFrame(holder.surface, hvReport)
                  } catch (_: Throwable) { false }
                  summaryFile.appendText("[VM_FRAME] drawn=$drawn (TCG/software fallback, no /dev/kvm)\n")
                  "VM Frame (drawn=$drawn)"
              } else {
                  VmEngineBridge.nativeBootContainer(rootDir.absolutePath, holder.surface)
              }
            val logFile = File(rootDir, "boot.log")

            while (isRunning) {
                val prepSummary = File(rootDir, "prep_summary.txt").let {
                      if (it.exists()) it.readText().takeLast(900) else ""
                  }
                  val liveLog = if (logFile.exists()) {
                    logFile.readText().takeLast(900)
                } else {
                    "Ожидание вывода гостевой ОС..."
                }
                runOnUiThread {
                    bootLog.text = """
                        [OK] Дисплей: ${w}x${h} | $vmStatus
                        [PREP]:
                        $prepSummary
                        [BOOT LOG]:
                        $liveLog
                    """.trimIndent()
                }
                Thread.sleep(700)
            }
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        isRunning = false
    }
}
