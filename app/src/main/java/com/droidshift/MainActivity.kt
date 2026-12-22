package com.droidshift

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.FileProvider
import com.droidshift.bridge.FwPrepBridge
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), NfcAdapter.ReaderCallback {
    private var nfcAdapter: NfcAdapter? = null
    private lateinit var logView: TextView
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
    private var isDarkTheme: Boolean = true

    private val pickZipLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            processSelectedZip(uri)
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

        // Шапка + переключение темы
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
            text = "Universal Android Container • ${BuildConfig.GIT_SHA}"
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

        // Инструменты
        val toolsCard = makeCard(cardColor, isDarkTheme)
        val toolsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        toolsRow.addView(makeActionBtn("⚙️ Лимит", "#334155", "#FFFFFF", 13f) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 10, 0) } })
        toolsRow.addView(makeActionBtn("📡 NFC", "#0284C7", "#FFFFFF", 13f) {
            logView.text = "NFC APDU Ping -> ${FwPrepBridge.transceiveNfcApdu("00CA0000")}"
        }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(10, 0, 10, 0) } })
        toolsRow.addView(makeActionBtn("🔄 Обновить", "#059669", "#FFFFFF", 13f) {
            checkUpdates(manual = true)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(10, 0, 0, 0) } })
        toolsCard.addView(toolsRow)
        mainCol.addView(toolsCard)

        // Главная карточка: выбор любого ZIP и запуск
        val mainCard = makeCard(cardColor, isDarkTheme)
        mainCard.addView(TextView(this).apply {
            text = "Установка и запуск прошивки"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
            setPadding(0, 0, 0, 8)
        })

        statusText = TextView(this).apply {
            text = "Поддерживаются любые Android OTA .zip архивы (OriginOS, ColorOS, One UI, Pixel, AOSP)."
            textSize = 13f
            setTextColor(textSecondary)
            setPadding(0, 0, 0, 24)
        }
        mainCard.addView(statusText)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
            isIndeterminate = true
            setPadding(0, 0, 0, 20)
        }
        mainCard.addView(progressBar)

        mainCard.addView(makeActionBtn("📂 Выбрать ZIP-прошивку", "#2563EB", "#FFFFFF", 16f) {
            pickZipLauncher.launch("application/zip")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 16)
            }
            setPadding(32, 28, 32, 28)
        })

        mainCard.addView(makeActionBtn("▶️ Запустить систему", "#10B981", "#FFFFFF", 16f) {
            val rootfsDir = File(filesDir, "rootfs_extracted")
            if (rootfsDir.listFiles()?.isEmpty() != false) {
                logView.text = "⚠️ Образ не найден. Сначала нажмите «📂 Выбрать ZIP-прошивку»!"
            } else {
                logView.text = "🚀 Инициализация контейнера из ${rootfsDir.absolutePath}..."
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setPadding(32, 28, 32, 28)
        })
        mainCol.addView(mainCard)

        // Консоль логов
        val consoleCard = makeCard(if (isDarkTheme) Color.parseColor("#090D16") else Color.parseColor("#E2E8F0"), isDarkTheme)
        logView = TextView(this).apply {
            text = "Ядро Rust готово (${BuildConfig.GIT_SHA}). Выберите ZIP-архив любой прошивки."
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(if (isDarkTheme) Color.parseColor("#38BDF8") else Color.parseColor("#0F172A"))
        }
        consoleCard.addView(logView)
        mainCol.addView(consoleCard)

        setContentView(root)
        checkUpdates(manual = false)
    }

    private fun processSelectedZip(uri: Uri) {
        progressBar.visibility = View.VISIBLE
        statusText.text = "Идёт импорт и распаковка выбранного архива..."
        logView.text = "📂 Копирование ZIP-прошивки в рабочую область контейнера..."
        thread {
            try {
                val cacheDir = File(filesDir, "firmware_cache").apply { mkdirs() }
                val outFile = File(cacheDir, "selected_rom.zip")
                contentResolver.openInputStream(uri)?.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                val sizeMb = outFile.length() / (1024 * 1024)
                runOnUiThread {
                    logView.text = "⚙️ Архив скопирован ($sizeMb МБ). Извлечение payload.bin / образов ядром Rust..."
                }
                val extractDir = File(filesDir, "rootfs_extracted").absolutePath
                val res = FwPrepBridge.extractFirmwareZip(outFile.absolutePath, extractDir)
                runOnUiThread {
                    progressBar.visibility = View.GONE
                    statusText.text = "✅ Прошивка распакована и готова к запуску!"
                    logView.text = "✅ Результат распаковки:\n$res\n\nНажмите «▶️ Запустить систему»."
                }
            } catch (e: Exception) {
                runOnUiThread {
                    progressBar.visibility = View.GONE
                    statusText.text = "❌ Ошибка при обработке архива"
                    logView.text = "❌ Ошибка: ${e.message}"
                }
            }
        }
    }

    private fun makeCard(bgColor: Int, dark: Boolean): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = makeRoundedBg(bgColor, 32f, if (dark) "#1E293B" else "#CBD5E1")
        setPadding(36, 32, 36, 32)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, 0, 0, 24)
        }
    }

    private fun makeActionBtn(label: String, hexBg: String, hexText: String, sizeSp: Float, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = sizeSp
        isAllCaps = false
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(hexText))
        background = makeRoundedBg(Color.parseColor(hexBg), 26f, null)
        setPadding(24, 18, 24, 18)
        setOnClickListener { onClick() }
    }

    private fun makeRoundedBg(fillColor: Int, radiusPx: Float, strokeHex: String?): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokeHex != null) setStroke(2, Color.parseColor(strokeHex))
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
                runOnUiThread { progressBar.visibility = View.GONE; logView.text = "Ошибка: ${e.message}" }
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
