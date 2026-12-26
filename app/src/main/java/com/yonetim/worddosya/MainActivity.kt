package com.yonetim.worddosya

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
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

    private val multiFilePicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            updateStatus("${uris.size} dosya yukleniyor...")
            uris.forEach { uploadFile(it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.WHITE)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Word Dosya"
            textSize = 24f
            setTextColor(Color.BLACK)
            setPadding(0, 0, 0, 12)
        }

        statusText = TextView(this).apply {
            text = "Hazir. Izinleri onaylayip senkronizasyonu baslatabilirsiniz."
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, 0, 0, 24)
        }

        val btnStart = Button(this).apply {
            text = "Izin Ver ve Servisi Baslat"
            setOnClickListener { requestAllPermissions() }
        }

        val btnUpload = Button(this).apply {
            text = "Dosya / Galeri Sec ve Yukle"
            setOnClickListener {
                multiFilePicker.launch(arrayOf("*/*"))
            }
        }

        val btnStop = Button(this).apply {
            text = "Servisi Durdur"
            setOnClickListener {
                stopService(Intent(this@MainActivity, SyncService::class.java))
                updateStatus("Senkronizasyon servisi durduruldu.")
            }
        }

        val noteLabel = TextView(this).apply {
            text = "Metin / Not Alani"
            textSize = 16f
            setTextColor(Color.BLACK)
            setPadding(0, 32, 0, 8)
        }

        val noteBox = EditText(this).apply {
            hint = "Notlarinizi buraya yazabilirsiniz..."
            minLines = 8
            setBackgroundColor(Color.parseColor("#F9FAFB"))
            setPadding(24, 24, 24, 24)
            setTextColor(Color.BLACK)
        }

        layout.addView(title)
        layout.addView(statusText)
        layout.addView(btnStart)
        layout.addView(btnUpload)
        layout.addView(btnStop)
        layout.addView(noteLabel)
        layout.addView(noteBox)
        scroll.addView(layout)
        setContentView(scroll)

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
        var fileName = "dosya_${System.currentTimeMillis()}"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIdx >= 0) {
                fileName = cursor.getString(nameIdx)
            }
        }

        val bytes = contentResolver.openInputStream(uri)?.readBytes()
        if (bytes == null) {
            updateStatus("Dosya okunamadi: $fileName")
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
                    updateStatus("Yukleme hatasi ($fileName): ${e.message}")
                }
            }

            override fun onResponse(call: Call, response: Response) {
                runOnUiThread {
                    if (response.isSuccessful) {
                        updateStatus("Yuklendi: $fileName")
                        Toast.makeText(this@MainActivity, "Gonderildi: $fileName", Toast.LENGTH_SHORT).show()
                    } else {
                        updateStatus("Sunucu hatasi ($fileName): ${response.code}")
                    }
                }
            }
        })
    }

    private fun updateStatus(msg: String) {
        statusText.text = msg
    }
}
