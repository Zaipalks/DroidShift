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
import java.io.File

class ContainerActivity : AppCompatActivity(), SurfaceHolder.Callback {
    private lateinit var bootLog: TextView
    private var romPath: String = ""
    private var romName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        romPath = intent.getStringExtra("rom_path") ?: ""
        romName = intent.getStringExtra("rom_name") ?: "Guest OS"

        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        // Графический холст SurfaceView для отрисовки экрана гостевой прошивки
        val surfaceView = SurfaceView(this).apply {
            holder.addCallback(this@ContainerActivity)
        }
        frame.addView(surfaceView)

        // Оверлей статуса загрузки поверх холста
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
        val dir = File(romPath)
        val files = dir.listFiles()?.joinToString("\n") { " • ${it.name} (${it.length() / (1024 * 1024)} МБ)" } ?: "Пусто"
        bootLog.text = """
            [OK] Графический контекст SurfaceView создан (${holder.surfaceFrame.width()}x${holder.surfaceFrame.height()})
            [OK] Рабочий каталог слота: $romPath
            
            Обнаруженные образы в слоте:
            $files
            
            [WAIT] Ожидание распаковки payload.bin -> ext4/erofs rootfs и запуска гостевого /init...
        """.trimIndent()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) {}
}
