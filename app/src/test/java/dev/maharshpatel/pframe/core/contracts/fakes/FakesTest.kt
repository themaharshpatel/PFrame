package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.getOrNull
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FakesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun immichPagesThroughAllNonMemoryPhotos() = runTest {
        val repo = FakeImmichRepository()
        val ids = mutableListOf<String>()
        var cursor: String? = null
        do {
            val page = repo.searchPage(PoolQuery(), cursor, pageSize = 4).getOrNull()!!
            ids += page.items.map { it.id }
            cursor = page.nextCursor
        } while (cursor != null)
        assertEquals(SampleData.photos.filterNot { it.isMemory }.map { it.id }, ids)
        assertEquals(ids.size, repo.countMatches(PoolQuery()).getOrNull())
        assertNull(repo.lastCallFailure.value)
    }

    @Test
    fun poolCyclesAndWalksBack() = runTest {
        val pool = FakePhotoPool(SampleData.photos.take(3))
        val a = pool.next(); val b = pool.next(); val c = pool.next()
        assertEquals(b, pool.previous())
        assertEquals(a, pool.previous())
        assertNull(pool.previous())
        assertEquals(b, pool.next())
        assertEquals(c, pool.next())
        assertEquals(a, pool.next())
    }

    @Test
    fun settingsExportWithoutSecretsHidesKey() = runTest {
        val repo = FakeSettingsRepository()
        repo.update { it.copy(server = it.server.copy(apiKey = SampleData.API_KEY, isConfigured = true)) }
        val file = File(tmp.root, "s.json")
        repo.exportTo(file)
        assertTrue(!file.readText().contains(SampleData.API_KEY))
        val imported = (repo.importFrom(file) as Outcome.Ok).value
        assertEquals("", imported.server.apiKey)
        assertEquals(false, imported.server.isConfigured)
    }

    @Test
    fun rootShellNeedsGrant() = runTest {
        val shell = FakeRootShell(RootStatus.Granted)
        assertTrue(shell.run(RootCommand.Sleep) is Outcome.Err)
        shell.probe()
        assertTrue(shell.run(RootCommand.Wake) is Outcome.Ok)
        assertEquals(listOf(RootCommand.Sleep, RootCommand.Wake), shell.commands)
    }
}
