package dev.maharshpatel.pframe.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.pickers.MatchCountState
import dev.maharshpatel.pframe.pickers.SourcesPanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
 * Cosmetic pass (2026-12-20) at the frame's size: segment labels stay on one line, sliders
 * show their value in a bubble while pressed, and no text is drawn black on black. Native
 * graphics so text is really measured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1138dp-h711dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsLayoutTest {

    @get:Rule
    val compose = createComposeRule()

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

    private fun SemanticsNode.textLayout(): TextLayoutResult? {
        val action = config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return null
        val results = mutableListOf<TextLayoutResult>()
        action(results)
        return results.firstOrNull()
    }

    private fun openGroup(group: SettingsGroup) {
        compose.onNodeWithTag(SettingsTags.group(group)).performClick()
        compose.waitForIdle()
    }

    @Test
    fun everySegmentLabelIsOnOneLineAndNotClipped() {
        show()
        var checked = 0
        for (group in SettingsGroup.entries) {
            openGroup(group)
            val labels = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, SettingsTags.SEGMENT_LABEL), useUnmergedTree = true)
                .fetchSemanticsNodes()
            for (node in labels) {
                val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty()
                val layout = requireNotNull(node.textLayout()) { "no layout for $text" }
                assertEquals("\"$text\" in ${group.name} wraps", 1, layout.lineCount)
                // Not clipped: the one line holds the whole label (nothing cut at maxLines = 1),
                // and the drawn line fits inside the label's bounds. (`hasVisualOverflow` is
                // not used: the semantics layout is built at the full constraint width, so it
                // reports a width overflow for every label narrower than its segment.)
                assertFalse("\"$text\" in ${group.name} is cut at one line", layout.multiParagraph.didExceedMaxLines)
                assertEquals("\"$text\" in ${group.name} is cut", text.length, layout.getLineEnd(0, visibleEnd = true))
                assertFalse("\"$text\" in ${group.name} is taller than its box", layout.didOverflowHeight)
                assertTrue(
                    "\"$text\" in ${group.name} is wider than its box",
                    layout.getLineRight(0) <= node.size.width + 1f && node.size.width <= layout.layoutInput.constraints.maxWidth,
                )
                checked++
            }
        }
        // Photos (date range, rating, order, refresh, Memories), Slideshow, Overlays, Weather, Schedule.
        assertTrue("only $checked segment labels found", checked >= 30)
    }

    @Test
    fun noTextIsDrawnBlack() {
        show()
        for (group in SettingsGroup.entries) {
            openGroup(group)
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .forEach { node ->
                    val layout = node.textLayout() ?: return@forEach
                    val text = layout.layoutInput.text.text
                    if (text.isBlank()) return@forEach
                    assertNotEquals("\"$text\" in ${group.name} is black", Color.Black, layout.layoutInput.style.color)
                }
        }
    }

    @Test
    fun sliderShowsItsValueInABubbleWhilePressed() {
        val f = show()
        openGroup(SettingsGroup.Slideshow)
        compose.onNodeWithTag(SettingsTags.SLIDER_BUBBLE, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Interval").performTouchInput { down(center) }
        compose.waitForIdle()
        val sec = f.vm.uiState.value.draft.slideshow.intervalSec
        val expected = if (sec < 60) "$sec s" else "${sec / 60} min"
        compose.onNodeWithTag(SettingsTags.SLIDER_BUBBLE, useUnmergedTree = true).assertTextEquals(expected)
        compose.onNodeWithContentDescription("Interval").performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithTag(SettingsTags.SLIDER_BUBBLE, useUnmergedTree = true).assertDoesNotExist()
    }
}
