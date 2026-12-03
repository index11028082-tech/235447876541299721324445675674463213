package org.rocket.wifible

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Bundle
import android.os.ParcelUuid
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.io.File
import java.util.Random
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private val TAG = "ROCKET"
    private lateinit var output: TextView
    private lateinit var inputMessage: EditText
    
    private var advertiser: BluetoothLeAdvertiser? = null
    private var currentCallback: AdvertiseCallback? = null
    @Volatile private var spam = false
    private var spamThread: Thread? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(30, 30, 30, 30)
        
        output = TextView(this)
        output.setPadding(0, 30, 0, 30)
        
        inputMessage = EditText(this)
        inputMessage.hint = "Текст рекламы"
        inputMessage.setText("ROCKET")

        val btnWifi = Button(this)
        btnWifi.text = "Показать Wi-Fi пароли (root)"
        btnWifi.setOnClickListener { dumpWifi() }

        val btnStart = Button(this)
        btnStart.text = "Старт BLE-спам"
        btnStart.setOnClickListener { startBleSpam() }

        val btnStop = Button(this)
        btnStop.text = "Стоп BLE-спам"
        btnStop.setOnClickListener { stopBleSpam() }
        
        root.addView(inputMessage)
        root.addView(btnWifi)
        root.addView(btnStart)
        root.addView(btnStop)
        root.addView(output)
        
        setContentView(root)

        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = bm.adapter
        if (adapter != null && adapter.isEnabled) {
            advertiser = adapter.bluetoothLeAdvertiser
        }

        ActivityCompat.requestPermissions(this, arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        ), 1)
    }

    private fun startBleSpam() {
        if (advertiser == null) { 
            output.text = "Ошибка: BLE не поддерживается или выключен" 
            return 
        }
        if (spam) return

        spam = true
        output.text = "BLE-спам запущен..."

        spamThread = Thread {
            val messageBytes = inputMessage.text.toString().toByteArray(Charsets.UTF_8)
            var safeBytes = messageBytes
            if (messageBytes.size > 20) {
                safeBytes = messageBytes.copyOf(20)
            }

            while (spam) {
                try {
                    val data = AdvertiseData.Builder()
                        .addServiceUuid(ParcelUuid(UUID.randomUUID()))
                        .addManufacturerData(0xFFFF, safeBytes)
                        .build()

                    val settings = AdvertiseSettings.Builder()
                        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                        .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                        .setConnectable(false)
                        .setTimeout(0)
                        .build()

                    val callback = object : AdvertiseCallback() {
                        override fun onStartFailure(errorCode: Int) {
                            Log.e(TAG, "Ошибка рекламы: $errorCode")
                        }
                    }
                    currentCallback = callback
                    
                    val adv = advertiser
                    if (adv != null) {
                        adv.startAdvertising(settings, data, callback)
                    }
                    
                    var waited = 0
                    while (spam && waited < 100) {
                        Thread.sleep(10)
                        waited += 10
                    }
                    
                    if (adv != null) {
                        adv.stopAdvertising(callback)
                    }
                    
                } catch (e: Exception) {
                    Log.e(TAG, "Ошибка в потоке BLE", e)
                }
            }
        }.start()
    }

    private fun stopBleSpam() {
        spam = false
        
        val callback = currentCallback
        val adv = advertiser
        if (callback != null && adv != null) {
            try {
                adv.stopAdvertising(callback)
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при остановке", e)
            }
        }
        currentCallback = null
        
        output.text = "BLE-спам остановлен."
    }

    private fun dumpWifi() {
        val paths = listOf(
            "/data/misc/apexdata/com.android.wifi/WifiConfigStore.xml",
            "/data/misc/wifi/WifiConfigStore.xml",
            "/data/misc/wifi/wpa_supplicant.conf"
        )
        val sb = StringBuilder()
        for (p in paths) {
            val f = File(p)
            if (f.exists() && f.canRead()) {
                sb.append("=== $p ===\n")
                val txt = f.readText()
                val ssidRegex = Regex("<string name=\"SSID\">\"?([^\"<]+)\"?</string>")
                val pskRegex = Regex("<string name=\"PreSharedKey\">\"?([^\"<]+)\"?</string>")
                val ssids = ssidRegex.findAll(txt).map { it.groupValues[1] }.toList()
                val psks = pskRegex.findAll(txt).map { it.groupValues[1] }.toList()
                for (i in ssids.indices) {
                    sb.append(ssids[i]).append(" -> ")
                       .append(psks.getOrNull(i) ?: "(нет/скрыт)").append("\n")
                }
            } else {
                sb.append("$p — нет доступа (нужен root)\n")
            }
        }
        output.text = sb.toString()
    }

    override fun onDestroy() {
        super.onDestroy()
        spam = false
        val callback = currentCallback
        val adv = advertiser
        if (callback != null && adv != null) {
            try {
                adv.stopAdvertising(callback)
            } catch (e: Exception) {
                // ignore
            }
        }
    }
}
