package dev.maharshpatel.pframe.core.log

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorTest {

    @After
    fun tearDown() {
        Log.redactor.setSecrets(emptyList())
        Log.setSinksForTest(emptyList())
    }

    @Test
    fun replacesEverySecret() {
        val r = Redactor()
        r.setSecrets(listOf("test-key", "gate-value"))
        assertEquals("key=*** header=*** again ***", r.redact("key=test-key header=gate-value again test-key"))
    }

    @Test
    fun longerSecretsFirstAndBlankIgnored() {
        val r = Redactor()
        r.setSecrets(listOf("abc", "abcdef", "", "  "))
        assertEquals("x *** y ***", r.redact("x abcdef y abc"))
        assertEquals("plain text", r.redact("plain text"))
    }

    @Test
    fun newSecretsReplaceOldOnes() {
        val r = Redactor()
        r.setSecrets(listOf("old-key"))
        r.setSecrets(listOf("new-key"))
        assertEquals("old-key ***", r.redact("old-key new-key"))
    }

    @Test
    fun logRedactsMessageAndStackBeforeSinks() {
        val lines = mutableListOf<String>()
        Log.setSinksForTest(listOf(LogSink { _, tag, message, stack -> lines += "$tag $message ${stack.orEmpty()}" }))
        Log.redactor.setSecrets(listOf("test-key"))
        Log.w("T", "sending test-key", IllegalStateException("bad test-key"))
        assertEquals(1, lines.size)
        assertFalse(lines[0].contains("test-key"))
        assertTrue(lines[0].contains("sending ***"))
        assertTrue(lines[0].contains("bad ***"))
    }

    @Test
    fun pathOnlyDropsHostAndQuery() {
        assertEquals("/api/assets/1/thumbnail", LogUrls.pathOnly("https://immich.test/api/assets/1/thumbnail?size=preview"))
        assertEquals("/api/x", LogUrls.pathOnly("https://immich.test:2283/api/x#frag"))
        assertEquals("/", LogUrls.pathOnly("https://immich.test"))
        assertEquals("/api/x", LogUrls.pathOnly("/api/x?key=1"))
    }
}
