package dev.maharshpatel.pframe.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlinx.coroutines.cancel
import java.io.File
import java.lang.reflect.Modifier
import java.util.IdentityHashMap

/**
 * F13 section 1 item 1: the shipped app uses no class from `core.contracts.fakes`.
 *
 * 1. [containerGraphHasNoFakes] builds the real [AppContainer], creates every object it holds
 *    and walks their fields (PFrame classes and Kotlin `Lazy` holders) by reflection. The
 *    release build uses the same `AppContainer` and `<Feature>Module` sources as debug: there
 *    are no `src/release` or `src/debug` Kotlin sources ([noBuildTypeSpecificSources]).
 * 2. [fakesAreUsedOnlyInPreviews] scans `src/main`: outside the fakes package, a fake may be
 *    referenced only inside a Compose preview function (a function whose name contains
 *    "preview", or any function in a `*Previews.kt` file).
 */
@RunWith(RobolectricTestRunner::class)
class NoFakesInReleaseTest {

    @Test
    fun containerGraphHasNoFakes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        // androidx.core declares this signature permission for RECEIVER_NOT_EXPORTED below
        // API 33; Android grants it to the app itself, Robolectric does not (F12's receiver).
        shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        val container = AppContainer(app)
        try {
            checkGraph(container)
        } finally {
            // Stop the services' background work so nothing leaks into later tests.
            container.appScope.cancel()
        }
    }

    private fun checkGraph(container: AppContainer) {

        val getters = AppContainer::class.java.declaredMethods.filter {
            Modifier.isPublic(it.modifiers) && it.parameterCount == 0 && it.name.startsWith("get") &&
                !it.returnType.isPrimitive
        }
        // Every service named in F00 section 4 is reached.
        val names = getters.map { it.name.removePrefix("get").replaceFirstChar(Char::lowercase) }.toSet()
        for (required in listOf(
            "settingsRepository", "secretStore", "immichRepository", "photoPool", "imageService",
            "weatherRepository", "rootShell", "homeRole", "screenController", "scheduleService",
            "appClock", "baseHttp", "immichHttp", "publicHttp", "watchdog", "workerFactory",
        )) {
            assertTrue("AppContainer has no public $required", required in names)
        }

        val found = mutableListOf<String>()
        val seen = IdentityHashMap<Any, Unit>()
        for (getter in getters) {
            val value = getter.invoke(container) ?: continue
            walk(value, "container.${getter.name}()", 0, seen, found)
        }
        walk(container, "container", 0, seen, found)
        assertEquals("Fakes reachable from AppContainer", emptyList<String>(), found)
        assertTrue("walked too little of the graph (${seen.size})", seen.size > 20)
    }

    private fun walk(value: Any, path: String, depth: Int, seen: IdentityHashMap<Any, Unit>, found: MutableList<String>) {
        if (seen.put(value, Unit) != null) return
        val type = value.javaClass
        if (type.name.startsWith(FAKES_PACKAGE)) {
            found += "$path: ${type.name}"
            return
        }
        if (depth >= MAX_DEPTH || !descendInto(type)) return
        var c: Class<*>? = type
        while (c != null && c != Any::class.java) {
            for (field in c.declaredFields) {
                if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive) continue
                val child = try {
                    field.isAccessible = true
                    field.get(value)
                } catch (_: Exception) {
                    null
                } ?: continue
                walk(child, "$path.${field.name}", depth + 1, seen, found)
            }
            c = c.superclass
        }
    }

    private fun descendInto(type: Class<*>): Boolean =
        type.name.startsWith(ROOT_PACKAGE) || type.name.startsWith("kotlin.") && type.name.contains("Lazy")

    @Test
    fun noBuildTypeSpecificSources() {
        val src = srcRoot().parentFile.parentFile
        for (dir in listOf("release", "debug")) {
            val kotlin = src.resolve(dir).walkTopDown().filter { it.extension in setOf("kt", "java") }.toList()
            assertEquals("$dir must not override main sources", emptyList<File>(), kotlin)
        }
    }

    @Test
    fun fakesAreUsedOnlyInPreviews() {
        val main = srcRoot()
        val fakesDir = main.resolve(FAKES_PACKAGE.replace('.', '/'))
        val fakeNames = fakesDir.listFiles()!!.filter { it.extension == "kt" }.flatMap { declaredNames(it.readText()) }.toSet()
        assertTrue("found no fake declarations in $fakesDir", "SampleData" in fakeNames && "FakePhotoPool" in fakeNames)

        val problems = mutableListOf<String>()
        main.walkTopDown().filter { it.extension == "kt" && !it.startsWith(fakesDir) }.forEach { file ->
            val lines = file.readLines()
            val usesFakes = lines.any { it.startsWith("import $FAKES_PACKAGE") }
            if (!usesFakes) return@forEach
            if (file.name.endsWith("Previews.kt")) return@forEach
            var currentFun = ""
            lines.forEachIndexed { i, line ->
                FUN.find(line)?.let { currentFun = it.groupValues[1] }
                if (line.startsWith("import") || line.trimStart().startsWith("*") || line.trimStart().startsWith("//")) return@forEachIndexed
                val used = fakeNames.firstOrNull { Regex("\\b$it\\b").containsMatchIn(line) } ?: return@forEachIndexed
                if (!currentFun.contains("review", ignoreCase = true)) {
                    problems += "${file.relativeTo(main)}:${i + 1} uses $used in $currentFun"
                }
            }
        }
        assertEquals("fakes used outside previews", emptyList<String>(), problems)
    }

    private fun declaredNames(text: String): List<String> =
        DECL.findAll(text).map { it.groupValues[1] }.toList()

    /** `app/src/main/java`, from the Gradle test working directory (the module). */
    private fun srcRoot(): File {
        val candidates = listOf(File("src/main/java"), File("app/src/main/java"))
        return candidates.firstOrNull { it.isDirectory }?.absoluteFile
            ?: error("main sources not found from ${File(".").absolutePath}")
    }

    private companion object {
        const val ROOT_PACKAGE = "dev.maharshpatel.pframe."
        const val FAKES_PACKAGE = "dev.maharshpatel.pframe.core.contracts.fakes"
        const val MAX_DEPTH = 8
        val FUN = Regex("""\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(""")
        val DECL = Regex("""^(?:public |internal )?(?:data |open |abstract )?(?:class|object|interface|fun|val)\s+(\w+)""", RegexOption.MULTILINE)
    }
}
