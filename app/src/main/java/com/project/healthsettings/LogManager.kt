package com.project.healthsettings

import androidx.compose.runtime.mutableStateListOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LogManager {
    val logs = mutableStateListOf<String>()

    fun addLog(message: String) {
        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        logs.add(0, "[$timestamp] $message")
        if (logs.size > 100) logs.removeAt(logs.size - 1)
    }
}