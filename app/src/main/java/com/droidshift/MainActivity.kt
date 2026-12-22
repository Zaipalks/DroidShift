package com.droidshift

import android.app.AlertDialog
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.droidshift.bridge.FwPrepBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), NfcAdapter.ReaderCallback {private var nfcAdapter: NfcAdapter? = null
private lateinit var logView: TextView
override fun onCreate(savedInstanceState: Bundle?) {
super.onCreate(savedInstanceState)
nfcAdapter = NfcAdapter.getDefaultAdapter(this)
val root = ScrollView(this)
val layout = LinearLayout(this).apply {
orientation = LinearLayout.VERTICAL
setPadding(48, 64, 48, 64)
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
val nfcTestBtn = Button(this).apply {
text = "2. Тест NFC-моста (APDU Ping через Rust)"
setOnClickListener {
val resp = FwPrepBridge.transceiveNfcApdu("00CA0000")
logView.text = "NFC Bridge Ping (00CA0000) -> Ответ Rust:\n$resp"
}
}
layout.addView(nfcTestBtn)
val updateBtn = Button(this).apply {
text = "3. Проверить обновления DroidShift на GitHub"
setOnClickListener {
checkUpdates(manual = true)
}
}
layout.addView(updateBtn)
try {
val profilesJson = FwPrepBridge.getProfilesJson()
val array = JSONArray(profilesJson)
logView.text = "Rust-ядро готово (сборка ${BuildConfig.GIT_SHA})! Профилей: ${array.length()}"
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
// Автоматическая проверка обновлений при запуске приложения
checkUpdates(manual = false)
}
private fun checkUpdates(manual: Boolean) {
if (manual) logView.text = "Проверка обновлений в репозитории Zaipalks/DroidShift..."
thread {
val res = FwPrepBridge.checkAppUpdateJson(BuildConfig.GIT_SHA)
runOnUiThread {
try {
val json = JSONObject(res)
if (json.optBoolean("has_update", false)) {
val latestId = json.getString("latest_id")
val notes = json.getString("release_notes")
val apkUrl = json.getString("apk_url")
AlertDialog.Builder(this)
.setTitle("Доступно обновление ($latestId)")
.setMessage("$notes\n\nСкачать и установить новую сборку?")
.setPositiveButton("Обновить") { _, _ ->
downloadAndInstallApk(apkUrl)
}
.setNegativeButton("Позже", null)
.show()
} else if (manual) {
logView.text = "У вас установлена актуальная версия (${BuildConfig.GIT_SHA}).\nОтвет API: $res"
}
} catch (e: Exception) {
if (manual) logView.text = "Ошибка проверки обновлений: $res"
}
}
}
}
private fun downloadAndInstallApk(apkUrl: String) {
logView.text = "Скачивание обновления с GitHub Releases..."
thread {
try {
val apkFile = File(cacheDir, "update.apk")
URL(apkUrl).openStream().use { input ->
apkFile.outputStream().use { output ->
input.copyTo(output)
}
}
val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", apkFile)
val installIntent = Intent(Intent.ACTION_VIEW).apply {
setDataAndType(uri, "application/vnd.android.package-archive")
addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
}
runOnUiThread {
logView.text = "Запуск установщика..."
startActivity(installIntent)
}
} catch (e: Exception) {
runOnUiThread {
logView.text = "Ошибка скачивания APK: ${e.message}"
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
atrInfo += "\nIsoDep подключен -> Ответ Rust APDU: $resp"
isoDep.close()
} catch (e: Exception) {
atrInfo += "\nОшибка IsoDep: ${e.message}"
}
}
runOnUiThread {
logView.text = "Обнаружена NFC-карта (Проброс в контейнер):\n$atrInfo"
}
}
}
