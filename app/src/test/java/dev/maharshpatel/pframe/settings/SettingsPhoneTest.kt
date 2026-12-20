package dev.maharshpatel.pframe.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.core.ui.PHONE_LANDSCAPE_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.PHONE_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.TABLET_QUALIFIERS
import dev.maharshpatel.pframe.pickers.MatchCountState
import dev.maharshpatel.pframe.pickers.PickerTags
import dev.maharshpatel.pframe.pickers.ScreenChecks.assertSegmentLabelsFit
import dev.maharshpatel.pframe.pickers.ScreenChecks.assertUsable
import dev.maharshpatel.pframe.pickers.SourcesPanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Settings on a phone held upright (phones and tablets, 2026-12-20): one column, list of
 * groups then a group's page, system Back returns to the list, every control fits the width
 * and no choice label is wrapped or cut. Native graphics so text is really measured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsPhoneTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = ZonedDateTime.of(2026, 12, 20, 9, 0, 0, 0, ZoneId.of("Europe/London"))

    private fun show(): SettingsFixture {
        val f = SettingsFixture(CONFIGURED, Dispatchers.Unconfined, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent {
            PFrameTheme {
                SettingsContent(
                    vm = f.vm,
                    platform = f.platform,
                    now = now,
                    weather = null,
                    onOpenLocation = {},
                    onViewLog = {},
                    onFinish = {},
                    sourcesPanel = { photos, onChange ->
                        SourcesPanel(photos, onChange, { _, _ -> }, MatchCountState(count = 12), {})
                    },
                )
            }
        }
        return f
    }

    private fun width(): Int = compose.onRoot().fetchSemanticsNode().size.width

    private fun pressBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun listThenGroupPageThenBackToTheList() {
        val f = show()
        val w = width()
        compose.onNodeWithTag(SettingsTags.GROUP_LIST).assertExists()
        compose.onNodeWithTag(SettingsTags.CLOSE).assertUsable(w)
        for (group in SettingsGroup.entries) {
            compose.onNodeWithTag(SettingsTags.group(group)).performScrollTo().assertUsable(w)
        }

        compose.onNodeWithTag(SettingsTags.group(SettingsGroup.System)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SettingsTags.GROUP_LIST).assertDoesNotExist()
        compose.onNodeWithTag(SettingsTags.row("frame_mode"), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(SettingsTags.GROUP_BACK).assertUsable(w)
        compose.onNodeWithTag(SettingsTags.CLOSE).assertUsable(w)

        // System Back closes the page, not settings.
        val updatesBefore = f.repo.updateCount
        pressBack()
        compose.onNodeWithTag(SettingsTags.GROUP_LIST).assertExists()
        assertFalse(f.vm.uiState.value.groupOpen)
        assertEquals(updatesBefore, f.repo.updateCount)

        // The back arrow does the same.
        compose.onNodeWithTag(SettingsTags.group(SettingsGroup.Server)).performClick()
        compose.onNodeWithTag(SettingsTags.row("server_url"), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(SettingsTags.GROUP_BACK).performClick()
        compose.onNodeWithTag(SettingsTags.GROUP_LIST).assertExists()

        // Back on the list leaves settings: the draft is applied.
        pressBack()
        assertTrue(f.repo.updateCount > updatesBefore)
    }

    @Test
    fun everyGroupPageFitsAndNoChoiceLabelIsCut() {
        show()
        val w = width()
        var labels = 0
        for (group in SettingsGroup.entries) {
            compose.onNodeWithTag(SettingsTags.group(group)).performScrollTo().performClick()
            compose.waitForIdle()
            labels += assertSegmentLabelsFit(compose, group.name)
            // Nothing tappable sticks out at the side.
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().forEach { node ->
                val b = node.boundsInRoot
                assertTrue("${group.name}: control at $b is outside the width $w", b.left >= -1f && b.right <= w + 1f)
            }
            pressBack()
        }
        assertTrue("only $labels choice labels found", labels >= 15)
    }

    @Test
    fun choicesThatDoNotFitBecomeADropdown() {
        val f = show()
        compose.onNodeWithTag(SettingsTags.group(SettingsGroup.Photos)).performClick()
        compose.waitForIdle()
        // Minimum rating has six options: too many for segments on a phone.
        val rating = compose.onNode(
            SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription, listOf("Minimum rating")),
        )
        rating.performScrollTo().assertUsable(width()).performClick()
        compose.onNodeWithTag(PickerTags.segmentOption("3 ★")).performClick()
        compose.waitForIdle()
        assertEquals(3, f.vm.uiState.value.draft.photos.minRating)
    }

    @Test
    fun logViewerFitsAPhone() {
        compose.setContent {
            PFrameTheme {
                LogViewerContent(listOf("line 1", "line 2"), LogViewerViewModel.pullCommand(null), {}, {})
            }
        }
        val w = width()
        listOf("Back", "Reload", "Copy path").forEach { compose.onNodeWithText(it).assertUsable(w) }
        compose.onNodeWithText("Share").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("line 2").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = PHONE_LANDSCAPE_QUALIFIERS)
    fun aPhoneOnItsSideKeepsTwoPanesAndLabelsFit() {
        show()
        compose.onNodeWithTag(SettingsTags.GROUP_LIST).assertDoesNotExist()
        var labels = 0
        for (group in SettingsGroup.entries) {
            compose.onNodeWithTag(SettingsTags.group(group)).performScrollTo().performClick()
            compose.waitForIdle()
            labels += assertSegmentLabelsFit(compose, "landscape ${group.name}")
        }
        assertTrue("only $labels choice labels found", labels >= 15)
    }

    @Test
    @Config(qualifiers = TABLET_QUALIFIERS)
    fun aTabletHeldUprightKeepsTwoPanesAndLabelsFit() {
        show()
        compose.onNodeWithTag(SettingsTags.GROUP_LIST).assertDoesNotExist()
        var labels = 0
        for (group in SettingsGroup.entries) {
            compose.onNodeWithTag(SettingsTags.group(group)).performScrollTo().performClick()
            compose.waitForIdle()
            labels += assertSegmentLabelsFit(compose, "tablet ${group.name}")
        }
        assertTrue("only $labels choice labels found", labels >= 15)
    }
}
