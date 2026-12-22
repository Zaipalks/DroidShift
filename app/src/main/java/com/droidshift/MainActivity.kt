package com.droidshift

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.droidshift.bridge.FwPrepBridge
import org.json.JSONArray
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 64)
        }
        root.addView(layout)

        val title = TextView(this).apply {
            text = "DroidShift Multi-OS Container"
            textSize = 22f
            setPadding(0, 0, 0, 24)
        }
        layout.addView(title)

        val logView = TextView(this).apply {
            text = "Инициализация Rust-ядра..."
            textSize = 14f
            setPadding(0, 24, 0, 32)
        }

        val devBtn = Button(this).apply {
            text = "Открыть меню разработчика (Отключить лимит процессов)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            }
        }
        layout.addView(devBtn)

        try {
            val profilesJson = FwPrepBridge.getProfilesJson()
            val array = JSONArray(profilesJson)
            logView.text = "Rust-ядро загружено! Доступно профилей: ${array.length()}"

            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.getString("id")
                val name = obj.getString("name")
                val model = obj.getString("model_code")

                val btn = Button(this).apply {
                    text = "Проверить OTA: $name ($model)"
                    setOnClickListener {
                        logView.text = "Запрос к серверу для $name..."
                        thread {
                            val res = FwPrepBridge.checkOtaJson(id)
                            runOnUiThread {
                                logView.text = "Ответ сервера ($name):\n$res"
                            }
                        }
                    }
                }
                layout.addView(btn)
            }
        } catch (e: Exception) {
            logView.text = "Ошибка загрузки Rust-ядра: ${e.message}"
        }

        layout.addView(logView)
        setContentView(root)
    }
}
