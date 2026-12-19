package dev.maharshpatel.pframe.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * F02 section 1: nothing in the app builds an `OkHttpClient` except `NetModule` (for
 * `baseHttp`); every other client must come from `baseHttp.newBuilder()` so all share one
 * thread pool and connection pool.
 */
class NoStrayOkHttpClientsTest {

    private val forbidden = Regex("""OkHttpClient\s*\(\s*\)|OkHttpClient\s*\.\s*Builder\s*\(\s*\)""")

    @Test
    fun `only NetModule creates an OkHttpClient`() {
        val root = File("src/main/java")
        assertTrue("run from the app module", root.isDirectory)
        val offenders = root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { it.name != "NetModule.kt" }
            .filter { file -> file.readLines().any { line -> !line.trimStart().startsWith("*") && forbidden.containsMatchIn(line) } }
            .map { it.path }
            .toList()
        assertEquals(emptyList<String>(), offenders)
    }
}
