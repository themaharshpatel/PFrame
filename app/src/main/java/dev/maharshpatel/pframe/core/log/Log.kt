package dev.maharshpatel.pframe.core.log

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * The app's only logger (F00 section 7, NFR-12). Writes to Logcat and to a rolling file
 * `getExternalFilesDir("logs")/pframe.log` (1 MB, 3 files), pullable with
 * `adb pull /sdcard/Android/data/dev.maharshpatel.pframe/files/logs`.
 *
 * Every message and stack trace passes through [redactor] first. Never log a full URL; use
 * [LogUrls.pathOnly]. Do not log in tight loops.
 *
 * Before [install] (and in JVM unit tests) messages go to no sink and are dropped.
 */
object Log {

    /** Hides the API key and header values; F01 updates it on each settings change. */
    val redactor = Redactor()

    @Volatile
    private var sinks: List<LogSink> = emptyList()

    /** The rolling file sink after [install], or null. */
    @Volatile
    var file: RollingFileSink? = null
        private set

    /** Starts logging to Logcat and the rolling file. Called once by `PFrameApp`. */
    fun install(context: Context) {
        val dir = context.getExternalFilesDir("logs") ?: File(context.filesDir, "logs")
        val fileSink = RollingFileSink(dir)
        file = fileSink
        sinks = listOf(LogcatSink, fileSink)
    }

    /** Replaces the sinks; for tests. */
    fun setSinksForTest(newSinks: List<LogSink>) {
        sinks = newSinks
    }

    /** The folder holding the log files, or null before [install]. */
    val logDirectory: File? get() = file?.dir

    /** Debug message. */
    fun d(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.Debug, tag, message, throwable)

    /** Info message. */
    fun i(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.Info, tag, message, throwable)

    /** Warning. */
    fun w(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.Warn, tag, message, throwable)

    /** Error. */
    fun e(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.Error, tag, message, throwable)

    private fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        val current = sinks
        if (current.isEmpty()) return
        val text = redactor.redact(message)
        val stack = throwable?.let { t ->
            val writer = StringWriter()
            t.printStackTrace(PrintWriter(writer))
            redactor.redact(writer.toString())
        }
        for (sink in current) {
            try {
                sink.write(level, tag, text, stack)
            } catch (_: Exception) {
                // Logging must never crash the app.
            }
        }
    }
}
