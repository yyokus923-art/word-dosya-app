package com.yonetim.worddosya

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class MdmAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        Toast.makeText(context, "Cihaz Yoneticisi (MDM) aktif edildi.", Toast.LENGTH_SHORT).show()
    }

    override fun onDisabled(context: Context, intent: Intent) {
        Toast.makeText(context, "Cihaz Yoneticisi devre disi birakildi.", Toast.LENGTH_SHORT).show()
    }
}
