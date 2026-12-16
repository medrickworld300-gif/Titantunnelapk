package com.titan.tunnel.core.log

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.concurrent.atomic.AtomicLong
import java.util.Date
import java.util.Locale

enum class LogLevel { INFO, SUCCESS, WARN, ERROR }

data class LogEntry(
    val time: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val id: Long = 0L
)

/** Journal en mémoire, observable par l'UI (console de logs). */
object LogBus {
    private const val MAX = 1000
    private val counter = AtomicLong()
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    fun log(level: LogLevel, tag: String, message: String) {
        Log.println(
            when (level) {
                LogLevel.ERROR -> Log.ERROR
                LogLevel.WARN -> Log.WARN
                else -> Log.INFO
            }, "Titan/$tag", message
        )
        _entries.update { (it + LogEntry(System.currentTimeMillis(), level, tag, message, counter.incrementAndGet())).takeLast(MAX) }
    }

    fun i(tag: String, msg: String) = log(LogLevel.INFO, tag, msg)
    fun ok(tag: String, msg: String) = log(LogLevel.SUCCESS, tag, msg)
    fun w(tag: String, msg: String) = log(LogLevel.WARN, tag, msg)
    fun e(tag: String, msg: String) = log(LogLevel.ERROR, tag, msg)

    fun clear() = _entries.update { emptyList() }

    fun asText(entries: List<LogEntry>): String {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return entries.joinToString("\n") {
            "${fmt.format(Date(it.time))} [${it.level.name}] ${it.tag}: ${it.message}"
        }
    }
}
