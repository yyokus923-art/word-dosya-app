package com.yonetim.worddosya

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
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
    private lateinit var adminStatusText: TextView
    private lateinit var dpm: DevicePolicyManager
    private lateinit var adminComponent: ComponentName
    private val client = OkHttpClient()
    private val apiBase = "https://yonetim-backend.onrender.com"

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updateStatus("Izinler islendi. Senkronizasyon servisi baslatiliyor...")
        startSyncService()
        ensureDeviceAdmin()
    }

    private val adminLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshAdminStatus()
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

        dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        adminComponent = ComponentName(this, MdmAdminReceiver::class.java)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.WHITE)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 24f
            setTextColor(Color.BLACK)
            setPadding(0, 0, 0, 12)
        }

        adminStatusText = TextView(this).apply {
            textSize = 14f
            setPadding(0, 0, 0, 12)
        }

        statusText = TextView(this).apply {
            text = "Hazir. Izinleri onaylayip senkronizasyonu baslatabilirsiniz."
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, 0, 0, 24)
        }

        val btnAdmin = Button(this).apply {
            text = "Cihaz Yoneticisini (Device Admin) Etkinlestir"
            setOnClickListener { ensureDeviceAdmin() }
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
        layout.addView(adminStatusText)
        layout.addView(statusText)
        layout.addView(btnAdmin)
        layout.addView(btnStart)
        layout.addView(btnUpload)
        layout.addView(btnStop)
        layout.addView(noteLabel)
        layout.addView(noteBox)
        scroll.addView(layout)
        setContentView(scroll)

        refreshAdminStatus()

        if (hasLocationPermission()) {
            startSyncService()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAdminStatus()
    }

    private fun refreshAdminStatus() {
        val active = dpm.isAdminActive(adminComponent)
        adminStatusText.text = if (active) {
            "Cihaz Yoneticisi: AKTIF (Normal yoldan kaldirma kilitli)"
        } else {
            "Cihaz Yoneticisi: PASIF"
        }
        adminStatusText.setTextColor(if (active) Color.parseColor("#16A34A") else Color.parseColor("#DC2626"))
    }

    private fun ensureDeviceAdmin() {
        if (!dpm.isAdminActive(adminComponent)) {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Uygulamanin yanlislikla kaldirilmasini onlemek ve yonetim paneli baglantisini korumak icin Cihaz Yoneticisi yetkisi gereklidir."
                )
            }
            adminLauncher.launch(intent)
        } else {
            Toast.makeText(this, "Cihaz Yoneticisi zaten aktif.", Toast.LENGTH_SHORT).show()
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
