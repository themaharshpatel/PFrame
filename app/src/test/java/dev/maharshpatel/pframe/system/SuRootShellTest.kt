package dev.maharshpatel.pframe.system

import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

class SuRootShellTest {

    private class FakeProcess(
        out: String = "",
        err: String = "",
        private val exit: Int = 0,
        private val finishes: Boolean = true,
    ) : RunningProcess {
        var destroyed = false
        var waitedMs = -1L
        override val stdout: InputStream = ByteArrayInputStream(out.toByteArray())
        override val stderr: InputStream = ByteArrayInputStream(err.toByteArray())
        override fun waitFor(timeoutMs: Long): Boolean {
            waitedMs = timeoutMs
            return finishes
        }
        override fun exitValue() = exit
        override fun destroy() {
            destroyed = true
        }
    }

    /** Answers each `su -c <text>` with [answer]; records the commands. */
    private class FakeFactory(private val answer: (String) -> FakeProcess?) : ProcessFactory {
        val commands = mutableListOf<List<String>>()
        val processes = mutableListOf<FakeProcess>()
        override fun start(command: List<String>): RunningProcess {
            commands += command
            val p = answer(command[2]) ?: throw IOException("Cannot run program \"su\": error=2, No such file or directory")
            processes += p
            return p
        }
    }

    private val granted = { text: String ->
        if (text == "id") FakeProcess(out = "uid=0(root) gid=0(root) groups=0(root) context=u:r:su:s0") else FakeProcess(out = "ok")
    }

    private fun shell(factory: ProcessFactory) =
        SuRootShell(factory, FakeDispatcherProvider(UnconfinedTestDispatcher()))

    @Test
    fun `uid 0 gives Granted and commands run with su -c`() = runTest {
        val factory = FakeFactory(granted)
        val shell = shell(factory)
        shell.probe()
        assertEquals(RootStatus.Granted, shell.status.value)
        assertEquals(listOf("su", "-c", "id"), factory.commands[0])

        val result = shell.run(RootCommand.AllowOverlay)
        assertEquals(Outcome.Ok("ok"), result)
        assertEquals(listOf("su", "-c", "appops set dev.maharshpatel.pframe SYSTEM_ALERT_WINDOW allow"), factory.commands[1])
        assertEquals(5_000L, factory.processes[1].waitedMs)
    }

    @Test
    fun `non-zero exit gives Denied`() = runTest {
        val shell = shell(FakeFactory { FakeProcess(err = "Permission denied", exit = 1) })
        shell.probe()
        assertEquals(RootStatus.Denied, shell.status.value)
        assertEquals(Outcome.Err(Failure.RootUnavailable), shell.run(RootCommand.Sleep))
    }

    @Test
    fun `denied text with exit 0 gives Denied`() = runTest {
        val shell = shell(FakeFactory { FakeProcess(out = "su: access denied", exit = 0) })
        shell.probe()
        assertEquals(RootStatus.Denied, shell.status.value)
    }

    @Test
    fun `no su binary gives Missing`() = runTest {
        val factory = FakeFactory { null }
        val shell = shell(factory)
        shell.probe()
        assertEquals(RootStatus.Missing, shell.status.value)
        assertEquals(Outcome.Err(Failure.RootUnavailable), shell.run(RootCommand.Wake))
    }

    @Test
    fun `probe timeout kills the process and gives Denied`() = runTest {
        val factory = FakeFactory { FakeProcess(finishes = false) }
        val shell = shell(factory)
        shell.probe()
        assertEquals(RootStatus.Denied, shell.status.value)
        assertTrue(factory.processes.single().destroyed)
    }

    @Test
    fun `command timeout kills the process and returns Timeout`() = runTest {
        val factory = FakeFactory { text -> if (text == "id") granted(text) else FakeProcess(finishes = false) }
        val shell = shell(factory)
        shell.probe()
        assertEquals(Outcome.Err(Failure.Timeout), shell.run(RootCommand.Sleep))
        assertTrue(factory.processes.last().destroyed)
        assertEquals(RootStatus.Granted, shell.status.value)
    }

    @Test
    fun `run probes first when status is unknown`() = runTest {
        val factory = FakeFactory(granted)
        val shell = shell(factory)
        assertEquals(Outcome.Ok("ok"), shell.run(RootCommand.Wake))
        assertEquals(listOf("id", "input keyevent KEYCODE_WAKEUP"), factory.commands.map { it[2] })
    }

    @Test
    fun `failed command returns Unknown with exit code`() = runTest {
        val factory = FakeFactory { text -> if (text == "id") granted(text) else FakeProcess(err = "boom", exit = 255) }
        val shell = shell(factory)
        val result = shell.run(RootCommand.WhitelistDoze)
        val cause = ((result as Outcome.Err).failure as Failure.Unknown).cause as RootCommandException
        assertEquals(255, cause.exitCode)
    }

    @Test
    fun `SetHome falls back to set-home-activity when cmd role fails`() = runTest {
        val factory = FakeFactory { text ->
            when {
                text == "id" -> granted(text)
                text.startsWith("cmd role") -> FakeProcess(err = "Unknown command", exit = 1)
                else -> FakeProcess(out = "done")
            }
        }
        val shell = shell(factory)
        assertEquals(Outcome.Ok("done"), shell.run(RootCommand.SetHome(RootCommands.HOME_COMPONENT)))
        assertEquals(
            listOf(
                "id",
                "cmd role add-role-holder android.app.role.HOME dev.maharshpatel.pframe 0",
                "cmd package set-home-activity dev.maharshpatel.pframe/.app.HomeAlias",
            ),
            factory.commands.map { it[2] },
        )
    }

    @Test
    fun `GrantStorage runs both grants`() = runTest {
        val factory = FakeFactory(granted)
        shell(factory).run(RootCommand.GrantStorage)
        assertEquals(3, factory.commands.size)
    }

    @Test
    fun `unsafe component is refused without running anything`() = runTest {
        val factory = FakeFactory(granted)
        val shell = shell(factory)
        val result = shell.run(RootCommand.RestoreHome("x; reboot"))
        assertTrue(result is Outcome.Err)
        assertEquals(listOf("id"), factory.commands.map { it[2] })
    }
}
