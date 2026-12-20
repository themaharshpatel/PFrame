package dev.maharshpatel.pframe.settings

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithText
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.pickers.MatchCountState
import dev.maharshpatel.pframe.pickers.SourcesPanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

/** F09 section 6: every catalog row is rendered in its group; leave dialog; log viewer. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1138dp-h711dp-land")
class SettingsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val now = ZonedDateTime.of(2026, 12, 20, 9, 0, 0, 0, ZoneId.of("Europe/London"))

    private fun show(f: SettingsFixture, finished: MutableList<String> = mutableListOf()) {
        compose.setContent {
            PFrameTheme {
                SettingsContent(
                    vm = f.vm,
                    platform = f.platform,
                    now = now,
                    weather = null,
                    onOpenLocation = {},
                    onViewLog = {},
                    onFinish = { finished += "finish" },
                    sourcesPanel = { photos, onChange ->
                        SourcesPanel(photos, onChange, { _, _ -> }, MatchCountState(count = 12), {})
                    },
                )
            }
        }
    }

    private fun fixture() = SettingsFixture(
        CONFIGURED,
        Dispatchers.Unconfined,
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    )

    @Test
    fun everyCatalogRowHasAControlInItsGroup() {
        val f = fixture()
        show(f)
        for (group in SettingsGroup.entries) {
            compose.onNodeWithTag(SettingsTags.group(group)).performClick()
            compose.waitForIdle()
            for (row in SettingsCatalog.rowsOf(group)) {
                compose.onNodeWithTag(row.tag, useUnmergedTree = true).assertExists("${row.id} in ${group.name}")
            }
            // Rows of other groups are not shown.
            SettingsCatalog.rows.filter { it.group != group }.forEach {
                compose.onNodeWithTag(it.tag, useUnmergedTree = true).assertDoesNotExist()
            }
        }
    }

    @Test
    fun blurStrengthIsDisabledForFillAndCrop() {
        val f = fixture()
        show(f)
        compose.onNodeWithTag(SettingsTags.group(SettingsGroup.Slideshow)).performClick()
        compose.onNodeWithText("Fill and crop").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Strong").assertIsNotEnabled()
    }

    @Test
    fun failedServerTestOnCloseOffersFixOrDiscard() {
        val f = fixture()
        f.immich.answer = Outcome.Err(Failure.InvalidApiKey)
        show(f)
        compose.runOnIdle { f.vm.edit { it.copy(server = it.server.copy(apiKey = "wrong")) } }
        compose.onNodeWithTag(SettingsTags.CLOSE).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SettingsTags.LEAVE_DIALOG).assertExists()
        assertEquals(2, compose.onAllNodesWithText("Immich rejected the API key.").fetchSemanticsNodes().size) // dialog and Server pane
        compose.onNodeWithTag(SettingsTags.LEAVE_DISCARD).performClick()
        compose.waitForIdle()
        assertEquals("test-key", f.repo.settings.value.server.apiKey)
        assertEquals(LeaveState.None, f.vm.uiState.value.leave)
    }

    @Test
    fun exitButtonFinishesAfterTheFlag() {
        val f = fixture()
        val finished = mutableListOf<String>()
        show(f, finished)
        compose.onNodeWithTag(SettingsTags.group(SettingsGroup.System)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Exit").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf("exitOnPurpose"), f.log.calls)
        assertEquals(listOf("finish"), finished)
    }

    @Test
    fun logViewerShowsLinesAndThePullCommand() {
        compose.setContent {
            PFrameTheme {
                LogViewerContent(listOf("line 1", "line 2"), LogViewerViewModel.pullCommand(null), {}, {})
            }
        }
        compose.onNodeWithText("line 2").assertExists()
        compose.onNodeWithText("Share").assertIsNotEnabled()
        compose.onNodeWithText("Copy path").performClick()
        compose.onNodeWithText("Copied: adb pull /sdcard/Android/data/dev.maharshpatel.pframe/files/logs").assertExists()
    }
}
