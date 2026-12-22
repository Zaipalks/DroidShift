package com.droidshift

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.droidshift.bridge.FwPrepBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), NfcAdapter.ReaderCallback {
    private var nfcAdapter: NfcAdapter? = null
    private lateinit var logView: TextView
    private var lastDownloadUrl: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        val root = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Увеличенный отступ сверху (130px), чтобы заголовок не залезал под камеру OnePlus 15
            setPadding(48, 130, 48, 80)
        }
        root.addView(layout)

        val title = TextView(this).apply {
            text = "DroidShift (${BuildConfig.GIT_SHA})"
            textSize = 22f
            setPadding(0, 0, 0, 24)
        }
        layout.addView(title)

        logView = TextView(this).apply {
            text = "Инициализация Rust-ядра..."
            textSize = 14f
            setPadding(0, 24, 0, 32)
        }

        val devBtn = Button(this).apply {
            text = "1. Меню разработчика (Отключить лимит процессов)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            }
        }
        layout.addView(devBtn)

        val customUrlInput = EditText(this).apply {
            hint = "Прямая ссылка на .zip прошивку (нажмите Google Pixel ниже или вставьте свою)"
            textSize = 13f
        }
        layout.addView(customUrlInput)

        val downloadAndExtractBtn = Button(this).apply {
            text = "⬇️ 2. Скачать и распаковать прошивку в контейнер"
            setOnClickListener {
                val url = customUrlInput.text.toString().trim().ifEmpty { lastDownloadUrl }
                if (url.isEmpty()) {
                    logView.text = "Сначала нажмите «Получить OTA: Google Pixel» ниже или вставьте ссылку на .zip!"
                } else {
                    downloadAndUnpackFirmware(url)
                }
            }
        }
        layout.addView(downloadAndExtractBtn)

        val bootBtn = Button(this).apply {
            text = "▶️ 3. Запустить выбранную систему (Boot Container)"
            setOnClickListener {
                val rootfsDir = File(filesDir, "rootfs_extracted")
                val payloadFile = File(rootfsDir, "payload.bin")
                if (!payloadFile.exists() && (rootfsDir.listFiles()?.isEmpty() != false)) {
                    logView.text = "⚠️ Сначала скачайте и распакуйте образ прошивки (Шаг 2)!"
                } else {
                    logView.text = "🚀 Инициализация изолированного пространства и монтирование образов из ${rootfsDir.absolutePath}..."
                }
            }
        }
        layout.addView(bootBtn)

        try {
            val profilesJson = FwPrepBridge.getProfilesJson()
            val array = JSONArray(profilesJson)
            logView.text = "Rust-ядро готово (${BuildConfig.GIT_SHA})! Нажмите кнопку прошивки ниже:"

            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.getString("id")
                val name = obj.getString("name")
                val model = obj.getString("model_code")

                val btn = Button(this).apply {
                    text = "Получить OTA: $name ($model)"
                    setOnClickListener {
                        logView.text = "Запрос ссылки для $name..."
                        thread {
                            val res = FwPrepBridge.checkOtaJson(id)
                            runOnUiThread {
                                try {
                                    val json = JSONObject(res)
                                    val url = json.optString("download_url", "")
                                    val note = json.optString("note", "")
                                    if (url.isNotEmpty()) {
                                        lastDownloadUrl = url
                                        customUrlInput.setText(url)
                                        logView.text = "✅ Ссылка получена для $name:\n$url\n\nТеперь нажмите «⬇️ 2. Скачать и распаковать прошивку»!"
                                    } else {
                                        logView.text = "ℹ️ $name:\n$note"
                                    }
                                } catch (e: Exception) {
                                    logView.text = "Ответ ($name):\n$res"
                                }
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

    private fun downloadAndUnpackFirmware(urlStr: String) {
        logView.text = "⏳ Шаг 1/2: Скачивание архива прошивки на телефон...\n$urlStr"
        thread {
            try {
                val fwDir = File(filesDir, "firmware_cache").apply { mkdirs() }
                val outFile = File(fwDir, "target_ota.zip")
                val conn = URL(urlStr).openConnection()
                val totalBytes = conn.contentLengthLong
                var downloaded = 0L
                var lastReport = 0L

                conn.getInputStream().use { input ->
                    outFile.outputStream().use { output ->
                        val buffer = ByteArray(65536)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (downloaded - lastReport > 25_000_000L) {
                                lastReport = downloaded
                                val mb = downloaded / (1024 * 1024)
                                val totalMb = if (totalBytes > 0) totalBytes / (1024 * 1024) else 0
                                runOnUiThread {
                                    logView.text = "⏳ Скачивание: $mb МБ / $totalMb МБ..."
                                }
                            }
                        }
                    }
                }

                runOnUiThread {
                    logView.text = "⚙️ Шаг 2/2: Распаковка payload.bin ядром Rust..."
                }

                val extractDir = File(filesDir, "rootfs_extracted").absolutePath
                val extractResult = FwPrepBridge.extractFirmwareZip(outFile.absolutePath, extractDir)

                runOnUiThread {
                    logView.text = "✅ Готово!\n$extractResult\nТеперь можно нажать «▶️ 3. Запустить выбранную систему»."
                }
            } catch (e: Exception) {
                runOnUiThread {
                    logView.text = "❌ Ошибка: ${e.message}"
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        nfcAdapter?.enableReaderMode(
            this,
            this,
            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
            null
        )
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableReaderMode(this)
    }

    override fun onTagDiscovered(tag: Tag?) {
        val uidHex = tag?.id?.joinToString("") { "%02X".format(it) } ?: "UNKNOWN"
        val isoDep = IsoDep.get(tag)
        var atrInfo = "UID: $uidHex"
        if (isoDep != null) {
            try {
                isoDep.connect()
                val resp = FwPrepBridge.transceiveNfcApdu("00A4040007A0000000031010")
                atrInfo += "\nIsoDep -> Rust APDU: $resp"
                isoDep.close()
            } catch (e: Exception) {
                atrInfo += "\nОшибка IsoDep: ${e.message}"
            }
        }
        runOnUiThread {
            logView.text = "NFC-карта (Проброс):\n$atrInfo"
        }
    }
}
