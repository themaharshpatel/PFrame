package dev.maharshpatel.pframe.core.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RollingFileSinkTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun rotatesAndKeepsThreeFiles() {
        val dir = File(tmp.root, "logs")
        val sink = RollingFileSink(dir, maxBytes = 200, keepFiles = 3)
        repeat(40) { sink.write(LogLevel.Info, "T", "line %02d %s".format(it, "x".repeat(20)), null) }
        sink.flush()
        val names = dir.list()!!.sorted()
        assertEquals(listOf("pframe.log", "pframe.log.1", "pframe.log.2"), names)
        assertTrue(dir.listFiles()!!.all { it.length() <= 200 })
        val last = sink.lastLines(3)
        assertEquals(3, last.size)
        assertTrue(last.last().contains("line 39"))
        assertFalse(sink.lastLines(1000).any { it.contains("line 00") })
    }

    @Test
    fun writesLevelTagAndStack() {
        val sink = RollingFileSink(tmp.root)
        sink.write(LogLevel.Error, "Tag", "boom", "stack line")
        sink.flush()
        val text = sink.current.readText()
        assertTrue(text.contains("E/Tag: boom"))
        assertTrue(text.contains("stack line"))
    }
}
