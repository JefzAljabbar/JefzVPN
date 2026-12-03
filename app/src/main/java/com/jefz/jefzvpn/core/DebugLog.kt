package com.jefz.jefzvpn.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Logger sederhana ke file lokal + penangkap uncaught exception, supaya crash
 * bisa dilihat langsung dari dalam app (tombol bug di TopAppBar) tanpa perlu adb/logcat.
 */
object DebugLog {
    private const val MAX_SIZE = 200_000
    private var logFile: File? = null

    fun init(context: Context) {
        logFile = File(context.filesDir, "jefzvpn_log.txt")
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            write("FATAL CRASH di thread ${thread.name}:\n${throwable.stackTraceToString()}")
            previousHandler?.uncaughtException(thread, throwable) ?: Runtime.getRuntime().exit(1)
        }
        write("=== App started ===")
    }

    fun write(message: String) {
        val f = logFile ?: return
        try {
            val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            f.appendText("[$time] $message\n")
            if (f.length() > MAX_SIZE) {
                val trimmed = f.readText().takeLast(MAX_SIZE / 2)
                f.writeText(trimmed)
            }
        } catch (e: Exception) { /* jangan sampai logger sendiri bikin crash */ }
    }

    fun read(): String = try { logFile?.readText()?.ifBlank { "(log masih kosong)" } ?: "(belum siap)" } catch (e: Exception) { "(gagal baca log)" }

    fun clear() { try { logFile?.writeText("") } catch (e: Exception) {} }
}
