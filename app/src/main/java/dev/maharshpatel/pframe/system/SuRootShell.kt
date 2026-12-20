package dev.maharshpatel.pframe.system

import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** A started OS process, so tests can replace [ProcessBuilder]. */
interface RunningProcess {
    /** Standard output. */
    val stdout: InputStream

    /** Standard error. */
    val stderr: InputStream

    /** Waits up to [timeoutMs]; true if the process ended. Blocking. */
    fun waitFor(timeoutMs: Long): Boolean

    /** Exit code; only valid after [waitFor] returned true. */
    fun exitValue(): Int

    /** Kills the process. */
    fun destroy()
}

/** Starts processes; throws [IOException] when the program does not exist. */
fun interface ProcessFactory {
    /** Starts [command] (program and arguments, no shell parsing). */
    @Throws(IOException::class)
    fun start(command: List<String>): RunningProcess
}

/** [ProcessFactory] backed by [ProcessBuilder]. */
object JavaProcessFactory : ProcessFactory {
    override fun start(command: List<String>): RunningProcess {
        val process = ProcessBuilder(command).start()
        try {
            process.outputStream.close()
        } catch (_: IOException) {
            // No stdin needed.
        }
        return object : RunningProcess {
            override val stdout: InputStream get() = process.inputStream
            override val stderr: InputStream get() = process.errorStream
            override fun waitFor(timeoutMs: Long) = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            override fun exitValue() = process.exitValue()
            override fun destroy() {
                process.destroyForcibly()
            }
        }
    }
}

/** A root command ended with a non-zero exit code. */
class RootCommandException(val exitCode: Int, val stderr: String) :
    IOException("root command failed with exit code $exitCode")

/**
 * [RootShell] that runs `su -c <command>`, or `su 0 sh -c <command>` on AOSP su (F11 section 2): one command at a time, 5 s
 * timeout (the process is killed on timeout), on the `io` dispatcher. Only the texts from
 * [RootCommands] are ever run.
 *
 * @param processFactory starts `su`.
 * @param dispatchers processes run on `io`.
 * @param timeoutMs per-process timeout.
 */
class SuRootShell(
    private val processFactory: ProcessFactory,
    private val dispatchers: DispatcherProvider,
    private val timeoutMs: Long = 5_000,
) : RootShell {

    private val mutex = Mutex()
    private val state = MutableStateFlow(RootStatus.Unknown)

    /** Readers are not children of the caller, so a stuck pipe never blocks a timeout. */
    private val readerScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    /** Root availability. */
    override val status: StateFlow<RootStatus> = state.asStateFlow()

    /** Runs `su -c id`: uid 0 is `Granted`, non-zero exit or "denied" is `Denied`, no `su` is `Missing`. */
    override suspend fun probe() {
        mutex.withLock { probeLocked() }
    }

    /**
     * Runs [cmd]. Probes first if root was never probed. Without root: `Err(RootUnavailable)`;
     * timeout: `Err(Timeout)`; non-zero exit: `Err(Unknown(RootCommandException))`.
     */
    override suspend fun run(cmd: RootCommand): Outcome<String> = mutex.withLock {
        if (state.value == RootStatus.Unknown) probeLocked()
        if (state.value != RootStatus.Granted) return@withLock Outcome.Err(Failure.RootUnavailable)
        val text = try {
            RootCommands.textOf(cmd)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Refused ${cmd::class.simpleName}: ${e.message}")
            return@withLock Outcome.Err(Failure.Unknown(e))
        }
        val outputs = StringBuilder()
        for (step in text.steps) {
            when (val result = execute(step).toOutcome()) {
                is Outcome.Ok -> outputs.append(result.value)
                is Outcome.Err -> {
                    val fallback = text.fallback
                    if (fallback == null) {
                        Log.w(TAG, "${cmd::class.simpleName} failed: ${result.failure}")
                        return@withLock result
                    }
                    Log.i(TAG, "${cmd::class.simpleName} failed, trying fallback")
                    return@withLock execute(fallback).toOutcome().also {
                        Log.i(TAG, "${cmd::class.simpleName} fallback ${if (it is Outcome.Ok) "ok" else "failed"}")
                    }
                }
            }
        }
        Log.i(TAG, "${cmd::class.simpleName} ok")
        Outcome.Ok(outputs.toString())
    }

    private suspend fun probeLocked() {
        val result = execute("id")
        state.value = when (result) {
            is Exec.Done -> if (result.exitCode == 0 && "uid=0" in result.stdout &&
                !result.stdout.contains("denied", ignoreCase = true)
            ) {
                RootStatus.Granted
            } else {
                RootStatus.Denied
            }
            Exec.NotFound -> RootStatus.Missing
            Exec.TimedOut -> RootStatus.Denied
        }
        Log.i(TAG, "Root probe: ${state.value}")
    }

    /** Chosen `su` argv style; null until the first command shows which one works. */
    private var style: SuStyle? = null

    private enum class SuStyle { DashC, Toybox }

    private fun argv(style: SuStyle, text: String): List<String> = when (style) {
        SuStyle.DashC -> listOf("su", "-c", text)
        SuStyle.Toybox -> listOf("su", "0", "sh", "-c", text)
    }

    /**
     * Runs [text] as root. The first call tries `su -c`; only when that fails with a usage
     * error ("invalid uid/gid", the AOSP/toybox su) is `su 0 sh -c` tried, and whichever
     * works is remembered. A real denial never falls back.
     */
    private suspend fun execute(text: String): Exec {
        style?.let { return executeWith(it, text) }
        val first = executeWith(SuStyle.DashC, text)
        if (first is Exec.Done && first.exitCode != 0 && first.isUsageError()) {
            val second = executeWith(SuStyle.Toybox, text)
            if (second is Exec.Done && second.exitCode == 0) {
                style = SuStyle.Toybox
                Log.i(TAG, "su style: toybox (su 0 sh -c)")
                return second
            }
            return first
        }
        if (first is Exec.Done && first.exitCode == 0) style = SuStyle.DashC
        return first
    }

    private fun Exec.Done.isUsageError(): Boolean =
        "invalid uid/gid" in stderr || "invalid uid/gid" in stdout

    private suspend fun executeWith(style: SuStyle, text: String): Exec = withContext(dispatchers.io) {
        val process = try {
            processFactory.start(argv(style, text))
        } catch (_: IOException) {
            return@withContext Exec.NotFound
        }
        val out = readerScope.readAll(process.stdout)
        val err = readerScope.readAll(process.stderr)
        val finished = runInterruptible { process.waitFor(timeoutMs) }
        if (!finished) {
            process.destroy()
            out.cancel()
            err.cancel()
            Log.w(TAG, "Root command timed out")
            return@withContext Exec.TimedOut
        }
        Exec.Done(process.exitValue(), out.await(), err.await())
    }

    private fun CoroutineScope.readAll(stream: InputStream): Deferred<String> = async {
        try {
            stream.bufferedReader().use { it.readText() }
        } catch (_: IOException) {
            ""
        }
    }

    private sealed interface Exec {
        data class Done(val exitCode: Int, val stdout: String, val stderr: String) : Exec
        data object NotFound : Exec
        data object TimedOut : Exec
    }

    private fun Exec.toOutcome(): Outcome<String> = when (this) {
        is Exec.Done -> if (exitCode == 0) {
            Outcome.Ok(stdout)
        } else {
            Outcome.Err(Failure.Unknown(RootCommandException(exitCode, stderr.take(200))))
        }
        Exec.NotFound -> {
            state.value = RootStatus.Missing
            Outcome.Err(Failure.RootUnavailable)
        }
        Exec.TimedOut -> Outcome.Err(Failure.Timeout)
    }

    private companion object {
        const val TAG = "RootShell"
    }
}
