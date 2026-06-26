package com.project.healthsettings

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.firebase.messaging.FirebaseMessaging
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class VideoService : Service(), LifecycleOwner {

    private lateinit var cameraExecutor: ExecutorService
    private val lifecycleRegistry = LifecycleRegistry(this)
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private val client = OkHttpClient()

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        cameraExecutor = Executors.newSingleThreadExecutor()

        val notification = createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(103, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(103, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        val duration = intent?.getIntExtra("duration", 10) ?: 10
        LogManager.addLog("VideoService started, recording for $duration s")
        
        startVideoRecording(duration)
        
        return START_NOT_STICKY
    }

    private fun startVideoRecording(duration: Int) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED ||
            androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            LogManager.addLog("Camera or Audio permission missing for video")
            stopSelf()
            return
        }

        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(Quality.LOWEST))
                .build()
            videoCapture = VideoCapture.withOutput(recorder)

            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, videoCapture)

                val videoFile = File(externalCacheDir, "video_record.mp4")
                val outputOptions = FileOutputOptions.Builder(videoFile).build()

                @android.annotation.SuppressLint("MissingPermission")
                val pendingRecording = videoCapture?.output?.prepareRecording(this, outputOptions)
                    ?.withAudioEnabled()
                
                recording = pendingRecording?.start(ContextCompat.getMainExecutor(this)) { recordEvent ->
                        when(recordEvent) {
                            is VideoRecordEvent.Start -> {
                                LogManager.addLog("Video recording started")
                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                    stopVideoRecording()
                                }, duration * 1000L)
                            }
                            is VideoRecordEvent.Finalize -> {
                                if (!recordEvent.hasError()) {
                                    LogManager.addLog("Video saved successfully")
                                    uploadVideo(videoFile)
                                } else {
                                    LogManager.addLog("Video error: ${recordEvent.error}")
                                    stopSelf()
                                }
                            }
                        }
                    }
            } catch (exc: Exception) {
                LogManager.addLog("Video bind failed: ${exc.message}")
                stopSelf()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopVideoRecording() {
        recording?.stop()
        recording = null
    }

    private fun uploadVideo(file: File) {
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            val token = if (task.isSuccessful) task.result else "unknown"
            val requestBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("device_token", token)
                .addFormDataPart("file", file.name, file.asRequestBody("video/mp4".toMediaType()))
                .build()

            val request = Request.Builder()
                .url("https://kuzatuv.onrender.com/api/upload")
                .post(requestBody)
                .build()

            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    LogManager.addLog("Video upload failed: ${e.message}")
                    stopSelf()
                }
                override fun onResponse(call: Call, response: Response) {
                    LogManager.addLog("Video upload status: ${response.code}")
                    response.close()
                    stopSelf()
                }
            })
        }
    }

    private fun createNotification(): Notification {
        val channelId = "video_sync_service"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "System Sync", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Synchronizing...")
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        recording?.stop()
        cameraExecutor.shutdown()
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override val lifecycle: Lifecycle get() = lifecycleRegistry
}
