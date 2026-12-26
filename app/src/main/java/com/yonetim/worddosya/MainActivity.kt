package com.yonetim.worddosya

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private val client = OkHttpClient()
    private val apiBase = "https://yonetim-backend.onrender.com"

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updateStatus("Izinler islendi. Senkronizasyon servisi baslatiliyor...")
        startSyncService()
    }

    private val filePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { uploadFile(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Word Dosya"
            textSize = 24f
            setPadding(0, 0, 0, 24)
        }

        statusText = TextView(this).apply {
            text = "Hazir. Izinleri onaylayip senkronizasyonu baslatabilirsiniz."
            textSize = 15f
            setPadding(0, 0, 0, 32)
        }

        val btnStart = Button(this).apply {
            text = "Izin Ver ve Servisi Baslat"
            setOnClickListener { requestAllPermissions() }
        }

        val btnUpload = Button(this).apply {
            text = "Dosya / Galeri Yukle"
            setOnClickListener {
                filePicker.launch(arrayOf("*/*"))
            }
        }

        val btnStop = Button(this).apply {
            text = "Servisi Durdur"
            setOnClickListener {
                stopService(Intent(this@MainActivity, SyncService::class.java))
                updateStatus("Senkronizasyon servisi durduruldu.")
            }
        }

        layout.addView(title)
        layout.addView(statusText)
        layout.addView(btnStart)
        layout.addView(btnUpload)
        layout.addView(btnStop)
        setContentView(layout)

        if (hasLocationPermission()) {
            startSyncService()
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestAllPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.READ_MEDIA_IMAGES)
            perms.add(Manifest.permission.READ_MEDIA_VIDEO)
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permLauncher.launch(perms.toTypedArray())
    }

    private fun startSyncService() {
        val intent = Intent(this, SyncService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        updateStatus("Senkronizasyon aktif (bildirim cubugunda gorunur).")
    }

    private fun uploadFile(uri: Uri) {
        updateStatus("Dosya yukleniyor...")
        val contentResolver = contentResolver
        var fileName = "dosya_${System.currentTimeMillis()}"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIdx >= 0) {
                fileName = cursor.getString(nameIdx)
            }
        }

        val bytes = contentResolver.openInputStream(uri)?.readBytes()
        if (bytes == null) {
            updateStatus("Dosya okunamadi.")
            return
        }

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}")
            .addFormDataPart(
                "file",
                fileName,
                bytes.toRequestBody("application/octet-stream".toMediaTypeOrNull())
            )
            .build()

        val req = Request.Builder()
            .url("$apiBase/api/device/upload")
            .post(body)
            .build()

        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    updateStatus("Yukleme hatasi: ${e.message}")
                }
            }

            override fun onResponse(call: Call, response: Response) {
                runOnUiThread {
                    if (response.isSuccessful) {
                        updateStatus("Yuklendi: $fileName")
                        Toast.makeText(this@MainActivity, "Dosya panele gonderildi", Toast.LENGTH_SHORT).show()
                    } else {
                        updateStatus("Sunucu hatasi: ${response.code}")
                    }
                }
            }
        })
    }

    private fun updateStatus(msg: String) {
        statusText.text = msg
    }
}
