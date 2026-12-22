package com.droidshift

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
import com.droidshift.bridge.FwPrepBridge
import org.json.JSONArray
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), NfcAdapter.ReaderCallback {
    private var nfcAdapter: NfcAdapter? = null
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
            text = "DroidShift Multi-OS Container"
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
                logView.text = "NFC Bridge Ping (00CA0000) -> Ответ Rust:\n$resp\n(Приложите карту к спинке телефона для чтения ISO-DEP)"
            }
        }
        layout.addView(nfcTestBtn)

        try {
            val profilesJson = FwPrepBridge.getProfilesJson()
            val array = JSONArray(profilesJson)
            logView.text = "Rust-ядро и NFC-мост готовы! Профилей: ${array.length()}"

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
