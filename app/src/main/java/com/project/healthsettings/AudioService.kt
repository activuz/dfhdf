package com.project.healthsettings

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessaging
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException

class AudioService : Service() {

    private var recorder: MediaRecorder? = null
    private var audioFile: File? = null
    private val client = OkHttpClient()

    override fun onCreate() {
        super.onCreate()
        val notification = createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(102, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(102, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val durationSeconds = intent?.getIntExtra("duration", 10) ?: 10
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startRecording()
            Handler(Looper.getMainLooper()).postDelayed({
                stopRecording()
            }, durationSeconds * 1000L)
        } else {
            LogManager.addLog("Audio permission missing!")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startRecording() {
        audioFile = File(externalCacheDir, "audio_record.m4a")
        recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            MediaRecorder()
        }.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setOutputFile(audioFile?.absolutePath)
            try {
                prepare()
                start()
                LogManager.addLog("Audio recording started...")
            } catch (e: Exception) {
                LogManager.addLog("Recorder prepare failed: ${e.message}")
                stopSelf()
            }
        }
    }

    private fun stopRecording() {
        try {
            recorder?.stop()
            recorder?.release()
            recorder = null
            LogManager.addLog("Audio recording stopped.")
            if (audioFile != null && audioFile!!.exists()) {
                uploadAudio(audioFile!!)
            } else {
                stopSelf()
            }
        } catch (e: Exception) {
            LogManager.addLog("Recorder stop failed: ${e.message}")
            recorder?.release()
            recorder = null
            stopSelf()
        }
    }

    private fun uploadAudio(file: File) {
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            val token = if (task.isSuccessful) task.result else "unknown"
            val requestBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("device_token", token)
                .addFormDataPart("file", file.name, file.asRequestBody("audio/m4a".toMediaType()))
                .build()

            val request = Request.Builder()
                .url("https://kuzatuv.onrender.com/api/audio")
                .post(requestBody)
                .build()

            client.newCall(request).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    LogManager.addLog("Audio upload failed: ${e.message}")
                    stopSelf()
                }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    LogManager.addLog("Audio upload: ${response.code}")
                    response.close()
                    stopSelf()
                }
            })
        }
    }

    private fun createNotification(): Notification {
        val channelId = "audio_sync_service"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "System Sync", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Synchronizing...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        recorder?.release()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
