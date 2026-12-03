package com.grmanager.diagnostics

import android.os.Build
import com.grmanager.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel {
    INFO,
    WARN,
    ERROR
}

data class LogEntry(
    val timestamp: String,
    val level: LogLevel,
    val tag: String,
    val message: String
)

/**
 * Thread-safe circular buffer holding the last 500 diagnostic log lines.
 */
object SessionLogBuffer {
    private const val MAX_ENTRIES = 500
    private val lock = Any()
    private val entries = ArrayDeque<LogEntry>(MAX_ENTRIES)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _errorCount = MutableStateFlow(0)
    val errorCount: StateFlow<Int> = _errorCount.asStateFlow()

    @Volatile
    var currentTransportState: String = "Disconnected"

    fun info(tag: String, message: String) = append(LogLevel.INFO, tag, message)

    fun warn(tag: String, message: String) = append(LogLevel.WARN, tag, message)

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val fullMessage = if (throwable != null) {
            "$message\n${throwable.stackTraceToString()}"
        } else {
            message
        }
        append(LogLevel.ERROR, tag, fullMessage)
    }

    private fun append(level: LogLevel, tag: String, message: String) {
        val entry = LogEntry(
            timestamp = synchronized(timeFormat) { timeFormat.format(Date()) },
            level = level,
            tag = tag,
            message = message
        )
        synchronized(lock) {
            if (entries.size >= MAX_ENTRIES) {
                val removed = entries.removeFirst()
                if (removed.level == LogLevel.ERROR) {
                    _errorCount.value = (_errorCount.value - 1).coerceAtLeast(0)
                }
            }
            entries.addLast(entry)
            if (level == LogLevel.ERROR) {
                _errorCount.value += 1
            }
            _logs.value = entries.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            _errorCount.value = 0
            _logs.value = emptyList()
        }
    }

    fun exportForAntigravity(): String {
        val snapshot = synchronized(lock) { entries.toList() }
        val header = buildString {
            appendLine("=== GR Manager Diagnostic Report ===")
            appendLine("App: GR Manager v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Transport/Session: $currentTransportState")
            appendLine("Entries: ${snapshot.size} (Errors: ${_errorCount.value})")
            appendLine("====================================")
        }
        val body = snapshot.joinToString("\n") { e ->
            "[${e.timestamp}] [${e.level.name}] [${e.tag}] ${e.message}"
        }
        return "$header\n$body"
    }
}
