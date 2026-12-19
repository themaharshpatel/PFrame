package dev.maharshpatel.pframe.core.log

import java.io.File
import java.io.FileWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Log level. */
enum class LogLevel(
    /** One-letter code written to the file. */
    val letter: Char,
) {
    /** Debug. */
    Debug('D'),

    /** Info. */
    Info('I'),

    /** Warning. */
    Warn('W'),

    /** Error. */
    Error('E'),
}

/** Receives already redacted log lines. */
fun interface LogSink {
    /** Writes one entry. [message] and [stack] are already redacted. */
    fun write(level: LogLevel, tag: String, message: String, stack: String?)
}

/** Writes to Logcat. */
internal object LogcatSink : LogSink {
    override fun write(level: LogLevel, tag: String, message: String, stack: String?) {
        val text = if (stack == null) message else "$message\n$stack"
        when (level) {
            LogLevel.Debug -> android.util.Log.d(tag, text)
            LogLevel.Info -> android.util.Log.i(tag, text)
            LogLevel.Warn -> android.util.Log.w(tag, text)
            LogLevel.Error -> android.util.Log.e(tag, text)
        }
    }
}

/**
 * Rolling log file (F00 section 7): `dir/pframe.log`, rotated to `pframe.log.1` and
 * `pframe.log.2` when it reaches [maxBytes], so at most [keepFiles] files exist. All writes
 * happen on one background thread, in order.
 *
 * @param dir log folder, created if missing.
 * @param maxBytes size at which the current file is rotated.
 * @param keepFiles number of files kept, including the current one.
 * @param executor single-thread executor for writes (tests may pass a direct one).
 */
class RollingFileSink(
    val dir: File,
    private val maxBytes: Long = 1_000_000L,
    private val keepFiles: Int = 3,
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pframe-log").apply { isDaemon = true }
    },
) : LogSink {

    /** The current log file. */
    val current: File get() = File(dir, FILE_NAME)

    override fun write(level: LogLevel, tag: String, message: String, stack: String?) {
        val time = LocalDateTime.now().format(TIME)
        val line = buildString {
            append(time).append(' ').append(level.letter).append('/').append(tag).append(": ").append(message)
            if (stack != null) append('\n').append(stack)
            append('\n')
        }
        executor.execute { append(line) }
    }

    /** Waits until queued writes are done (tests, crash handler). */
    fun flush(timeoutMs: Long = 2_000) {
        val done = java.util.concurrent.CountDownLatch(1)
        executor.execute { done.countDown() }
        done.await(timeoutMs, TimeUnit.MILLISECONDS)
    }

    /**
     * The last [n] lines over all kept files, oldest first. Blocking file I/O: call off the
     * main thread. Used by the log viewer (F09).
     */
    fun lastLines(n: Int): List<String> {
        flush()
        val files = (keepFiles - 1 downTo 1).map { File(dir, "$FILE_NAME.$it") } + current
        val lines = ArrayDeque<String>()
        for (file in files) {
            if (!file.isFile) continue
            file.forEachLine { line ->
                lines.addLast(line)
                if (lines.size > n) lines.removeFirst()
            }
        }
        return lines.toList()
    }

    private fun append(line: String) {
        try {
            if (!dir.isDirectory) dir.mkdirs()
            val file = current
            if (file.length() + line.length > maxBytes && file.length() > 0) rotate()
            FileWriter(file, true).use { it.write(line) }
        } catch (_: Exception) {
            // Logging must never crash the app.
        }
    }

    private fun rotate() {
        File(dir, "$FILE_NAME.${keepFiles - 1}").delete()
        for (i in keepFiles - 2 downTo 1) {
            val from = File(dir, "$FILE_NAME.$i")
            if (from.exists()) from.renameTo(File(dir, "$FILE_NAME.${i + 1}"))
        }
        current.renameTo(File(dir, "$FILE_NAME.1"))
    }

    /** Companion with the file name. */
    companion object {
        /** Name of the current log file. */
        const val FILE_NAME = "pframe.log"
        private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    }
}
