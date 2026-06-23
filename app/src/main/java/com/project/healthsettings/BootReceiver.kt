package com.project.healthsettings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || 
            intent.action == "android.intent.action.QUICKBOOT_POWERON") {
            
            // Kickstart the app using TransparentActivity to ensure background services 
            // can start with full permissions on Android 12-14+
            val kickstartIntent = Intent(context, TransparentActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("action", "boot_start")
            }
            context.startActivity(kickstartIntent)
        }
    }
}
