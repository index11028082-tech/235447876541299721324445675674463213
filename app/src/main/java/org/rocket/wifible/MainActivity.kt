package org.rocket.wifible

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private val TAG = "ROCKET_SENDER"
    private lateinit var output: TextView
    private lateinit var inputName: EditText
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
        
        inputName = EditText(this)
        inputName.hint = "Имя устройства (до 10 символов)"
        inputName.setText("MY_NAME")

        inputMessage = EditText(this)
        inputMessage.hint = "Текст рекламы"
        inputMessage.setText("HELLO")

        val btnStart = Button(this)
        btnStart.text = "Старт вещания"
        btnStart.setOnClickListener { startBleSpam() }

        val btnStop = Button(this)
        btnStop.text = "Стоп"
        btnStop.setOnClickListener { stopBleSpam() }
        
        root.addView(inputName)
        root.addView(inputMessage)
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
        output.text = "Вещание запущено..."

        spamThread = Thread {
            val messageBytes = inputMessage.text.toString().toByteArray(Charsets.UTF_8)
            var safeBytes = messageBytes
            if (messageBytes.size > 20) {
                safeBytes = messageBytes.copyOf(20)
            }

            while (spam) {
                try {
                    val deviceName = inputName.text.toString().take(10)
                    
                    val data = AdvertiseData.Builder()
                        .setIncludeDeviceName(true) 
                        .addManufacturerData(0xFFFF, safeBytes)
                        .build()

                    val settings = AdvertiseSettings.Builder()
                        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                        .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                        .setConnectable(false)
                        .setTimeout(0)
                        .build()

                    // ВАЖНО: проверяем разрешение перед сменой имени
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
                        val adapter = bm.adapter
                        if (adapter != null && adapter.isEnabled) {
                            try {
                                adapter.setName(deviceName) // Используем метод setName
                            } catch (e: SecurityException) {
                                Log.e(TAG, "Нет прав на смену имени")
                            }
                        }
                    }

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
                    while (spam && waited < 1000) {
                        Thread.sleep(50)
                        waited += 50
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
        output.text = "Вещание остановлено."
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
