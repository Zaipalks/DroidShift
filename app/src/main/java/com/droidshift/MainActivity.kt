package com.droidshift

import android.app.AlertDialog
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.FileProvider
import com.droidshift.bridge.FwPrepBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), NfcAdapter.ReaderCallback {
    private var nfcAdapter: NfcAdapter? = null
    private lateinit var logView: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var customUrlInput: EditText
    private var lastDownloadUrl: String = ""
    private var isDarkTheme: Boolean = true

    private val pickZipLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            progressBar.visibility = View.VISIBLE
            progressBar.isIndeterminate = true
            logView.text = "📂 Копирование локального ZIP в песочницу..."
            thread {
                try {
                    val outFile = File(File(filesDir, "firmware_cache").apply { mkdirs() }, "local_ota.zip")
                    contentResolver.openInputStream(uri)?.use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    runOnUiThread { logView.text = "⚙️ Распаковка payload.bin ядром Rust..." }
                    val res = FwPrepBridge.extractFirmwareZip(outFile.absolutePath, File(filesDir, "rootfs_extracted").absolutePath)
                    runOnUiThread { progressBar.visibility = View.GONE; logView.text = "✅ Готово!\n$res" }
                } catch (e: Exception) {
                    runOnUiThread { progressBar.visibility = View.GONE; logView.text = "❌ Ошибка: ${e.message}" }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("droidshift_prefs", Context.MODE_PRIVATE)
        isDarkTheme = prefs.getBoolean("dark_theme", true)
        AppCompatDelegate.setDefaultNightMode(
            if (isDarkTheme) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )

        super.onCreate(savedInstanceState)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        val bgColor = if (isDarkTheme) Color.parseColor("#0B0F19") else Color.parseColor("#F1F5F9")
        val cardColor = if (isDarkTheme) Color.parseColor("#161E31") else Color.parseColor("#FFFFFF")
        val textPrimary = if (isDarkTheme) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
        val textSecondary = if (isDarkTheme) Color.parseColor("#94A3B8") else Color.parseColor("#475569")

        val root = ScrollView(this).apply { setBackgroundColor(bgColor) }
        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 135, 44, 80)
        }
        root.addView(mainCol)

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 32)
        }
        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleBox.addView(TextView(this).apply {
            text = "DroidShift"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
        })
        titleBox.addView(TextView(this).apply {
            text = "Multi-OS Container • Сборка ${BuildConfig.GIT_SHA}"
            textSize = 13f
            setTextColor(textSecondary)
        })
        headerRow.addView(titleBox)

        headerRow.addView(Button(this).apply {
            text = if (isDarkTheme) "☀️ Светлая" else "🌙 Тёмная"
            textSize = 12f
            isAllCaps = false
            setTextColor(textPrimary)
            background = makeRoundedBg(cardColor, 28f, if (isDarkTheme) "#2A3650" else "#CBD5E1")
            setPadding(28, 12, 28, 12)
            setOnClickListener {
                prefs.edit().putBoolean("dark_theme", !isDarkTheme).apply()
                recreate()
            }
        })
        mainCol.addView(headerRow)

        val toolsCard = makeCard(cardColor, isDarkTheme)
        toolsCard.addView(TextView(this).apply {
            text = "Подготовка устройства и мосты"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
            setPadding(0, 0, 0, 16)
        })

        val toolsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        toolsRow.addView(makeActionBtn("⚙️ Лимит", "#334155", "#FFFFFF") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 10, 0) }
        })
        toolsRow.addView(makeActionBtn("📡 NFC", "#0284C7", "#FFFFFF") {
            logView.text = "NFC APDU Ping -> ${FwPrepBridge.transceiveNfcApdu("00CA0000")}"
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(10, 0, 10, 0) }
        })
        toolsRow.addView(makeActionBtn("🔄 Обновить", "#059669", "#FFFFFF") {
            checkUpdates(manual = true)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(10, 0, 0, 0) }
        })
        toolsCard.addView(toolsRow)
        mainCol.addView(toolsCard)

        val runnerCard = makeCard(cardColor, isDarkTheme)
        runnerCard.addView(TextView(this).apply {
            text = "Активный образ и запуск контейнера"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
            setPadding(0, 0, 0, 12)
        })

        customUrlInput = EditText(this).apply {
            hint = "Прямая ссылка на .zip прошивку"
            textSize = 13f
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            background = makeRoundedBg(if (isDarkTheme) Color.parseColor("#0F172A") else Color.parseColor("#F8FAFC"), 20f, if (isDarkTheme) "#334155" else "#CBD5E1")
            setPadding(24, 20, 24, 20)
        }
        runnerCard.addView(customUrlInput)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
            max = 100
            setPadding(0, 16, 0, 8)
        }
        runnerCard.addView(progressBar)

        val runnerBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 16, 0, 0)
        }
        runnerBtnRow.addView(makeActionBtn("⬇️ Скачать и распаковать", "#2563EB", "#FFFFFF") {
            val url = customUrlInput.text.toString().trim().ifEmpty { lastDownloadUrl }
            if (url.isEmpty()) logView.text = "Выберите прошивку ниже или вставьте ссылку!" else downloadAndUnpackFirmware(url)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f).apply { setMargins(0, 0, 12, 0) }
        })
        runnerBtnRow.addView(makeActionBtn("▶️ Запустить ОС", "#10B981", "#FFFFFF") {
            val rootfsDir = File(filesDir, "rootfs_extracted")
            if (rootfsDir.listFiles()?.isEmpty() != false) logView.text = "⚠️ Сначала скачайте и распакуйте образ прошивки!"
            else logView.text = "🚀 Запуск контейнера из ${rootfsDir.absolutePath}..."
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(12, 0, 0, 0) }
        })
        runnerCard.addView(runnerBtnRow)

        runnerCard.addView(makeActionBtn("📂 Выбрать скачанный .zip с телефона (Vivo / ColorOS / Samsung)", "#4F46E5", "#FFFFFF") {
            pickZipLauncher.launch("application/zip")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 14, 0, 0) }
        })
        mainCol.addView(runnerCard)

        mainCol.addView(TextView(this).apply {
            text = "Доступные прошивки (OTA)"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
            setPadding(8, 12, 0, 16)
        })

        try {
            val array = JSONArray(FwPrepBridge.getProfilesJson())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.getString("id")
                val name = obj.getString("name")
                val model = obj.getString("model_code")
                val brand = obj.getString("brand")
                val badgeColor = when (brand) {
                    "GooglePixel" -> "#10B981"
                    "VivoOriginOS" -> "#3B82F6"
                    "OppoColorOS" -> "#06B6D4"
                    "SamsungOneUI" -> "#6366F1"
                    else -> "#64748B"
                }

                val osCard = makeCard(cardColor, isDarkTheme)
                val topRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val infoCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                infoCol.addView(TextView(this).apply {
                    text = name
                    textSize = 16f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(textPrimary)
                })
                infoCol.addView(TextView(this).apply {
                    text = "Модель: $model • ARM64"
                    textSize = 12f
                    setTextColor(textSecondary)
                })
                topRow.addView(infoCol)
                topRow.addView(makeActionBtn("Получить OTA", badgeColor, "#FFFFFF") {
                    logView.text = "Запрос сервера для $name..."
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
                                    logView.text = "✅ Ссылка получена для $name:\n$url\n\nНажмите «⬇️ Скачать и распаковать»!"
                                } else {
                                    logView.text = "ℹ️ $name:\n$note"
                                }
                            } catch (e: Exception) {
                                logView.text = "Ответ ($name):\n$res"
                            }
                        }
                    }
                })
                osCard.addView(topRow)
                mainCol.addView(osCard)
            }
        } catch (e: Exception) {}

        val consoleCard = makeCard(if (isDarkTheme) Color.parseColor("#090D16") else Color.parseColor("#E2E8F0"), isDarkTheme)
        logView = TextView(this).apply {
            text = "Система готова (${BuildConfig.GIT_SHA}). Выберите профиль прошивки."
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(if (isDarkTheme) Color.parseColor("#38BDF8") else Color.parseColor("#0F172A"))
        }
        consoleCard.addView(logView)
        mainCol.addView(consoleCard)

        setContentView(root)
        checkUpdates(manual = false)
    }

    private fun makeCard(bgColor: Int, dark: Boolean): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = makeRoundedBg(bgColor, 32f, if (dark) "#1E293B" else "#CBD5E1")
        setPadding(36, 32, 36, 32)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 24) }
    }

    private fun makeActionBtn(label: String, hexBg: String, hexText: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(hexText))
        background = makeRoundedBg(Color.parseColor(hexBg), 24f, null)
        setPadding(24, 16, 24, 16)
        setOnClickListener { onClick() }
    }

    private fun makeRoundedBg(fillColor: Int, radiusPx: Float, strokeHex: String?): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokeHex != null) setStroke(2, Color.parseColor(strokeHex))
    }

    private fun downloadAndUnpackFirmware(urlStr: String) {
        if (!urlStr.startsWith("http")) {
            logView.text = "❌ Некорректная ссылка: $urlStr"
            return
        }
        try {
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val fileName = "droidshift_ota_${System.currentTimeMillis()}.zip"
            val req = DownloadManager.Request(Uri.parse(urlStr))
                .setTitle("DroidShift: Загрузка прошивки")
                .setDescription(fileName)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, fileName)

            val downloadId = dm.enqueue(req)
            progressBar.visibility = View.VISIBLE
            progressBar.isIndeterminate = true
            logView.text = "⬇️ Загрузка запущена в шторке уведомлений Android!\nФайл: $fileName"

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                    if (id == downloadId) {
                        unregisterReceiver(this)
                        val downloadedFile = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
                        logView.text = "⚙️ Загрузка завершена! Распаковка payload.bin через Rust..."
                        thread {
                            val res = FwPrepBridge.extractFirmwareZip(
                                downloadedFile.absolutePath,
                                File(filesDir, "rootfs_extracted").absolutePath
                            )
                            runOnUiThread {
                                progressBar.visibility = View.GONE
                                logView.text = "✅ Прошивка готова!\n$res\nНажмите «▶️ Запустить ОС»."
                            }
                        }
                    }
                }
            }
            registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), Context.RECEIVER_EXPORTED)
        } catch (e: Exception) {
            logView.text = "❌ Ошибка запуска загрузки: ${e.message}"
        }
    }

    private fun checkUpdates(manual: Boolean) {
        if (manual) logView.text = "Проверка обновлений на GitHub..."
        thread {
            val res = FwPrepBridge.checkAppUpdateJson(BuildConfig.GIT_SHA)
            runOnUiThread {
                try {
                    val json = JSONObject(res)
                    if (json.optBoolean("has_update", false)) {
                        AlertDialog.Builder(this)
                            .setTitle("Доступно обновление DroidShift")
                            .setMessage("${json.getString("latest_id")}\n${json.getString("release_notes")}\n\nОбновить?")
                            .setPositiveButton("Обновить") { _, _ -> downloadAndInstallApk(json.getString("apk_url")) }
                            .setNegativeButton("Позже", null).show()
                    } else if (manual) logView.text = "Установлена актуальная сборка (${BuildConfig.GIT_SHA})."
                } catch (e: Exception) { if (manual) logView.text = "Ошибка проверки: $res" }
            }
        }
    }

    private fun downloadAndInstallApk(apkUrl: String) {
        progressBar.visibility = View.VISIBLE
        progressBar.isIndeterminate = true
        logView.text = "Скачивание обновления APK..."
        thread {
            try {
                val apkFile = File(cacheDir, "update_${System.currentTimeMillis()}.apk")
                cacheDir.listFiles()?.filter { it.name.startsWith("update_") }?.forEach { it.delete() }
                URL(apkUrl).openStream().use { input -> apkFile.outputStream().use { output -> input.copyTo(output) } }
                val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", apkFile)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                runOnUiThread { progressBar.visibility = View.GONE; startActivity(intent) }
            } catch (e: Exception) {
                runOnUiThread { progressBar.visibility = View.GONE; logView.text = "Ошибка скачивания APK: ${e.message}" }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        nfcAdapter?.enableReaderMode(this, this, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null)
    }

override fun onPause() { super.onPause(); nfcAdapter?.disableReaderMode(this) }
override fun onTagDiscovered(tag: Tag?) {
val uidHex = tag?.id?.joinToString("") { "%02X".format(it) } ?: "UNKNOWN"
val isoDep = IsoDep.get(tag)
var atrInfo = "UID: $uidHex"
if (isoDep != null) {
try {
isoDep.connect()
atrInfo += "\nIsoDep -> Rust APDU: ${FwPrepBridge.transceiveNfcApdu("00A4040007A0000000031010")}"
isoDep.close()
} catch (e: Exception) { atrInfo += "\nОшибка: ${e.message}" }
}
runOnUiThread { logView.text = "NFC-карта (Проброс):\n$atrInfo" }
}
}
