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
import android.provider.OpenableColumns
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), NfcAdapter.ReaderCallback {
    private var vmFrameSwitch: android.widget.Switch? = null
    private var nfcAdapter: NfcAdapter? = null
    private lateinit var logView: TextView
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var romsListContainer: LinearLayout
    private var isDarkTheme: Boolean = true
    private var selectedRomId: String = ""

    private val pickFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) processSelectedFile(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("droidshift_prefs", Context.MODE_PRIVATE)
        isDarkTheme = prefs.getBoolean("dark_theme", true)
        selectedRomId = prefs.getString("selected_rom_id", "") ?: ""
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
            text = "Multi-ROM Container • ${BuildConfig.GIT_SHA}"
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

        // Карточка добавления новой прошивки
        val addCard = makeCard(cardColor, isDarkTheme)
        addCard.addView(TextView(this).apply {
            text = "Добавить новую прошивку"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
            setPadding(0, 0, 0, 8)
        })

        statusText = TextView(this).apply {
            text = "Выберите файл прошивки или образ. DroidShift сохранит оригинал и определит его формат."
            textSize = 13f
            setTextColor(textSecondary)
            setPadding(0, 0, 0, 20)
        }
        addCard.addView(statusText)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
            isIndeterminate = true
            setPadding(0, 0, 0, 18)
        }
        addCard.addView(progressBar)

        addCard.addView(makeActionBtn("📂 Импортировать файл", "#2563EB", "#FFFFFF", 16f) {
            pickFileLauncher.launch(arrayOf("*/*"))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setPadding(32, 26, 32, 26)
        })
        mainCol.addView(addCard)

        // Нижнее окно: Список добавленных прошивок
        mainCol.addView(TextView(this).apply {
            text = "Мои прошивки (нажмите для выбора)"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
            setPadding(8, 8, 0, 14)
        })

        vmFrameSwitch = android.widget.Switch(this).apply {
            text = "Режим: VM Frame (TCG / ANativeWindow)"
            textSize = 13f
            setPadding(0, 8, 0, 12)
        }
        mainCol.addView(vmFrameSwitch)
        romsListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        mainCol.addView(romsListContainer)

        // Консоль логов
        val consoleCard = makeCard(if (isDarkTheme) Color.parseColor("#090D16") else Color.parseColor("#E2E8F0"), isDarkTheme)
        logView = TextView(this).apply {
            text = "Ядро Rust готово (${BuildConfig.GIT_SHA})."
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(if (isDarkTheme) Color.parseColor("#38BDF8") else Color.parseColor("#0F172A"))
        }
        consoleCard.addView(logView)
        mainCol.addView(consoleCard)

        setContentView(root)
        refreshRomsList()
        checkUpdates(manual = false)
    }

    private fun getFileNameFromUri(uri: Uri): String {
        var result = "imported_image"
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) {
                result = it.getString(0) ?: result
            }
        }
        return result.substringAfterLast('/').substringAfterLast('\\')
    }

    private fun processSelectedFile(uri: Uri) {
        val romId = "rom_${System.currentTimeMillis()}"
        val romDir = File(filesDir, "roms/$romId")
        val sourceFile = File(romDir, "source.bin")
        val rootfsDir = File(romDir, "rootfs")
        val displayName = getFileNameFromUri(uri)
        val mimeType = contentResolver.getType(uri) ?: "application/octet-stream"

        progressBar.visibility = View.VISIBLE
        statusText.text = "Импорт файла: $displayName"
        logView.text = "Копирование оригинального файла..."

        thread {
            try {
                if (!romDir.mkdirs() && !romDir.isDirectory) {
                    throw IllegalStateException("Не удалось создать каталог прошивки")
                }

                val input = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Не удалось открыть выбранный файл")

                input.use { stream ->
                    sourceFile.outputStream().buffered().use { output ->
                        stream.copyTo(output)
                    }
                }

                if (sourceFile.length() == 0L) {
                    throw IllegalStateException("Выбран пустой файл")
                }

                if (!rootfsDir.mkdirs() && !rootfsDir.isDirectory) {
                    throw IllegalStateException("Не удалось создать каталог rootfs")
                }

                val detectedFormat = RomFileAnalyzer.detect(sourceFile)
                val sizeBytes = sourceFile.length()
                val sizeMb = sizeBytes / (1024L * 1024L)

                saveRomMetadata(
                    romId,
                    displayName,
                    sizeMb,
                    rootfsDir.absolutePath,
                    sourceFile.absolutePath,
                    mimeType,
                    sizeBytes,
                    detectedFormat
                )

                runOnUiThread {
                    progressBar.visibility = View.GONE
                    statusText.text = "Файл импортирован. Можно просмотреть его информацию."
                    logView.text = "Импорт завершён: $displayName\nФормат: $detectedFormat"
                    refreshRomsList()
                }
            } catch (e: Exception) {
                romDir.deleteRecursively()
                runOnUiThread {
                    progressBar.visibility = View.GONE
                    statusText.text = "Не удалось импортировать файл"
                    logView.text = "Ошибка импорта: ${e.message}"
                }
            }
        }
    }

    private fun saveRomMetadata(
        id: String,
        name: String,
        sizeMb: Long,
        path: String,
        sourcePath: String,
        mimeType: String,
        sizeBytes: Long,
        detectedFormat: String
    ) {
        val metaFile = File(filesDir, "roms_registry.json")
        val arr = if (metaFile.exists()) JSONArray(metaFile.readText()) else JSONArray()

        arr.put(JSONObject().apply {
            put("id", id)
            put("name", name)
            put("size_mb", sizeMb)
            put("path", path)
            put("source_path", sourcePath)
            put("source_name", name)
            put("mime_type", mimeType)
            put("size_bytes", sizeBytes)
            put("detected_format", detectedFormat)
            put("analysis_status", "imported")
            put("launch_ready", false)
        })

        metaFile.writeText(arr.toString())
    }

    private fun deleteRom(id: String) {
        val metaFile = File(filesDir, "roms_registry.json")
        if (!metaFile.exists()) return
        val oldArr = JSONArray(metaFile.readText())
        val newArr = JSONArray()
        for (i in 0 until oldArr.length()) {
            val item = oldArr.getJSONObject(i)
            if (item.getString("id") != id) newArr.put(item)
        }
        metaFile.writeText(newArr.toString())
        File(File(filesDir, "roms"), id).deleteRecursively()
        if (selectedRomId == id) selectedRomId = ""
        refreshRomsList()
        logView.text = "🗑️ Слот прошивки удалён."
    }

    private fun refreshRomsList() {
        romsListContainer.removeAllViews()
        val cardColor = if (isDarkTheme) Color.parseColor("#161E31") else Color.parseColor("#FFFFFF")
        val textPrimary = if (isDarkTheme) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
        val textSecondary = if (isDarkTheme) Color.parseColor("#94A3B8") else Color.parseColor("#475569")

        val metaFile = File(filesDir, "roms_registry.json")
        val arr = if (metaFile.exists()) JSONArray(metaFile.readText()) else JSONArray()

        if (arr.length() == 0) {
            val emptyCard = makeCard(cardColor, isDarkTheme)
            emptyCard.addView(TextView(this).apply {
                text = "Список пуст. Нажмите «📂 Импортировать файл» выше, чтобы добавить первую систему."
                textSize = 13f
                setTextColor(textSecondary)
            })
            romsListContainer.addView(emptyCard)
            return
        }

        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val id = item.getString("id")
            val name = item.getString("name")
            val sizeMb = item.optLong("size_mb", 0L)
            val path = item.getString("path")
            val isSelected = (id == selectedRomId)

            val romCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = makeRoundedBg(cardColor, 30f, if (isSelected) "#10B981" else if (isDarkTheme) "#1E293B" else "#CBD5E1")
                setPadding(34, 28, 34, 28)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, 20)
                }
                setOnClickListener {
                    selectedRomId = id
                    getSharedPreferences("droidshift_prefs", Context.MODE_PRIVATE).edit().putString("selected_rom_id", id).apply()
                    logView.text = "✅ Выбрана система: $name"
                    refreshRomsList()
                }
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(this).apply {
                text = if (isSelected) "● $name" else name
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (isSelected) Color.parseColor("#10B981") else textPrimary)
            })
            info.addView(TextView(this).apply {
                text = "Размер: $sizeMb МБ • Формат: ${item.optString("detected_format", "Старая запись")} • ${if (isSelected) "Выбрана" else "Нажмите для выбора"}"
                textSize = 12f
                setTextColor(textSecondary)
            })
            row.addView(info)

            val launchReady = item.optBoolean("launch_ready", true)
            val detectedFormat = item.optString("detected_format", "Старая запись")

            row.addView(makeActionBtn(
                if (launchReady) "▶️ Пуск" else "ℹ️ Инфо",
                if (launchReady) "#10B981" else "#475569",
                "#FFFFFF",
                12f
            ) {
                selectedRomId = id
                if (launchReady) {
                    refreshRomsList()
                    val launchIntent = Intent(this, ContainerActivity::class.java).apply {
                        putExtra("rom_path", path)
                        putExtra("rom_name", name)
                        putExtra("engine_mode", if (vmFrameSwitch?.isChecked == true) "vm_frame" else "proot")
                    }
                    startActivity(launchIntent)
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("Информация об импортированном файле")
                        .setMessage(
                            "Имя: ${item.optString("source_name", name)}\n" +
                            "Формат: $detectedFormat\n" +
                            "MIME: ${item.optString("mime_type", "неизвестен")}\n" +
                            "Размер: ${item.optLong("size_bytes", 0L)} байт\n\n" +
                            "Файл сохранён без изменений. Проверка совместимости и запуск ещё не реализованы."
                        )
                        .setPositiveButton("ОК", null)
                        .show()
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(12, 0, 10, 0) }
            })

            row.addView(makeActionBtn("🗑️", "#EF4444", "#FFFFFF", 12f) {
                deleteRom(id)
            })

            romCard.addView(row)
            romsListContainer.addView(romCard)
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
        background = makeRoundedBg(Color.parseColor(hexBg), 24f, null)
        setPadding(24, 16, 24, 16)
        setOnClickListener { onClick() }
    }

    private fun makeRoundedBg(fillColor: Int, radiusPx: Float, strokeHex: String?): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokeHex != null) setStroke(3, Color.parseColor(strokeHex))
    }

    private fun checkUpdates(manual: Boolean) {
        if (manual) logView.text = "Проверка обновлений на GitHub..."
        thread {
            val res = FwPrepBridge.checkAppUpdateJson(BuildConfig.BUILD_NUM.toString())
            runOnUiThread {
                try {
                    val json = JSONObject(res)
                    if (json.optBoolean("has_update", false)) {
                        AlertDialog.Builder(this)
                            .setTitle("Доступно обновление DroidShift")
                            .setMessage("${json.getString("latest_id")}\n${json.getString("release_notes")}\n\nОбновить?")
                            .setPositiveButton("Обновить") { _, _ -> downloadAndInstallApk(json.getString("apk_url")) }
                            .setNegativeButton("Позже", null).show()
                    } else if (manual) logView.text = "Установлена актуальная сборка #${BuildConfig.BUILD_NUM} (${BuildConfig.GIT_SHA})."
} catch (e: Exception) { if (manual) logView.text = "Ошибка проверки: $res" }
}
}
}
    private fun downloadAndInstallApk(apkUrl: String) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            logView.text = "⚠️ Разрешите установку из неизвестных источников для DroidShift!"
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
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
