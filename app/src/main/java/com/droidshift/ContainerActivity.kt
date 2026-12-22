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

    override fun surfaceCreated(holder: SurfaceHolder) {
        val w = holder.surfaceFrame.width()
        val h = holder.surfaceFrame.height()
        bootLog.text = "[OK] SurfaceView (${w}x${h})\n[RUN] Проверка rootfs..."

        thread {
            val fsReport = FwPrepBridge.prepareSlotRootfs(romPath)
            val rootDir = File(romPath, "root").apply { mkdirs() }
            val initFile = File(rootDir, "system/bin/init")
            val extractDetails = StringBuilder()

            if (!initFile.exists()) {
                val extractorBin = File(applicationInfo.nativeLibraryDir, "libextract_erofs.so")
                extractDetails.append("Bin: ${extractorBin.absolutePath} (exists=${extractorBin.exists()}, exec=${extractorBin.canExecute()})\n")
                val partitions = listOf("system", "vendor", "product", "system_ext", "odm")

                for (part in partitions) {
                    val imgFile = File(romPath, "$part.img")
                    if (!imgFile.exists()) continue

                    val targetOut = if (part == "system") rootDir else File(rootDir, part).apply { if (exists()) deleteRecursively(); mkdirs() }
                    runOnUiThread {
                        bootLog.text = "⚙️ Распаковка EROFS: $part.img -> ${targetOut.name}/\nЭто займёт 10-30 секунд..."
                    }

                    if (extractorBin.exists()) {
                        try {
                            val pb = ProcessBuilder(
                                extractorBin.absolutePath,
                                "--extract=${targetOut.absolutePath}",
                                "--overwrite",
                                imgFile.absolutePath
                            )
                            pb.redirectErrorStream(true)
                            val proc = pb.start()
                            val outText = proc.inputStream.bufferedReader().readText().trim()
                            val code = proc.waitFor()
                            val shortOut = outText.lines().takeLast(3).joinToString(" | ")
                            extractDetails.append("• $part: exit=$code ($shortOut)\n")
                        } catch (e: Exception) {
                            extractDetails.append("• $part: EXC=${e.message}\n")
                        }
                    }
                }
                val rootChildren = rootDir.list()?.take(8)?.joinToString(", ") ?: "empty"
                extractDetails.append("root/ содержит: [$rootChildren]")
            } else {
                extractDetails.append("• EROFS уже распакован (/system/bin/init найден)")
            }

            val vmStatus = VmEngineBridge.nativeBootContainer(rootDir.absolutePath, holder.surface)
            runOnUiThread {
                bootLog.text = """
                    [OK] Дисплей: ${w}x${h}
                    $fsReport
                    [EROFS EXTRACT]:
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
