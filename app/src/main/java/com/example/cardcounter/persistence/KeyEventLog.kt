package com.example.cardcounter.persistence

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 极轻量本地关键事件日志滚存：异步单线程追加写盘，双文件轮换（总上限 512 KB），
 * 仅记录关键生命周期与识别/入账节点，供脱离电脑或无线调试断开后事后复盘。
 */
class KeyEventLog internal constructor(
    private val dir: File,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val clock: () -> Long = System::currentTimeMillis,
    private val mirrorToLogcat: Boolean = true
) {
    private val currentFile = File(dir, CURRENT_FILE_NAME)
    private val prevFile = File(dir, PREV_FILE_NAME)
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "card-counter-keylog").apply { isDaemon = true }
    }

    fun i(tag: String, message: String) {
        if (mirrorToLogcat) Log.i(tag, message)
        enqueue("I", tag, message, null)
    }

    fun w(tag: String, message: String, error: Throwable? = null) {
        if (mirrorToLogcat) {
            if (error != null) Log.w(tag, message, error) else Log.w(tag, message)
        }
        enqueue("W", tag, message, error)
    }

    fun e(tag: String, message: String, error: Throwable? = null) {
        if (mirrorToLogcat) {
            if (error != null) Log.e(tag, message, error) else Log.e(tag, message)
        }
        enqueue("E", tag, message, error)
    }

    private fun enqueue(level: String, tag: String, message: String, error: Throwable?) {
        val timestampMs = runCatching { clock() }.getOrElse { System.currentTimeMillis() }
        runCatching {
            executor.execute {
                runCatching {
                    appendLine(timestampMs, level, tag, message, error)
                }
            }
        }
    }

    private fun appendLine(
        timestampMs: Long,
        level: String,
        tag: String,
        message: String,
        error: Throwable?
    ) {
        if (!dir.exists()) dir.mkdirs()
        val suffix = if (error != null) " ${error.javaClass.simpleName}: ${error.message}" else ""
        val line = "${dateFormat.format(Date(timestampMs))} $level/$tag $message$suffix\n"
        val bytes = line.toByteArray(Charsets.UTF_8)
        if (currentFile.exists() && currentFile.length() > 0L && currentFile.length() + bytes.size > maxFileBytes) {
            if (prevFile.exists()) prevFile.delete()
            currentFile.renameTo(prevFile)
        }
        FileOutputStream(currentFile, true).use { it.write(bytes) }
    }

    internal fun flushForTest() {
        executor.submit {}.get()
    }

    companion object {
        const val DEFAULT_MAX_FILE_BYTES = 256L * 1024L
        internal const val CURRENT_FILE_NAME = "events.log"
        internal const val PREV_FILE_NAME = "events.prev.log"
        private const val LOG_DIR_NAME = "card_counter_logs"

        @Volatile
        private var instance: KeyEventLog? = null

        fun get(context: Context): KeyEventLog =
            instance ?: synchronized(this) {
                instance ?: KeyEventLog(File(context.applicationContext.filesDir, LOG_DIR_NAME)).also {
                    instance = it
                }
            }
    }
}
