package dev.maharshpatel.pframe.pickers

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/** Layout checks shared by the phone and tablet screen tests (2026-12-20). */
object ScreenChecks {

    /** Text layout of a text node, or null. */
    fun SemanticsNode.textLayout(): TextLayoutResult? {
        val action = config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return null
        val results = mutableListOf<TextLayoutResult>()
        action(results)
        return results.firstOrNull()
    }

    /**
     * Every segmented-choice label on screen (segments and dropdowns) is on one line and not
     * cut. Returns how many were checked.
     */
    fun assertSegmentLabelsFit(compose: ComposeTestRule, where: String): Int {
        val labels = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, PickerTags.SEGMENT_LABEL), useUnmergedTree = true)
            .fetchSemanticsNodes()
        for (node in labels) {
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty()
            val layout = requireNotNull(node.textLayout()) { "no layout for $text" }
            assertEquals("\"$text\" in $where wraps", 1, layout.lineCount)
            assertFalse("\"$text\" in $where is cut at one line", layout.multiParagraph.didExceedMaxLines)
            assertEquals("\"$text\" in $where is cut", text.length, layout.getLineEnd(0, visibleEnd = true))
            assertFalse("\"$text\" in $where is taller than its box", layout.didOverflowHeight)
            assertTrue(
                "\"$text\" in $where is wider than its box",
                layout.getLineRight(0) <= node.size.width + 1f && node.size.width <= layout.layoutInput.constraints.maxWidth,
            )
        }
        return labels.size
    }

    /** The control is shown, inside the window's width, tappable, and at least 48 dp to touch. */
    fun SemanticsNodeInteraction.assertUsable(windowWidthPx: Int): SemanticsNodeInteraction {
        assertIsDisplayed()
        assertHasClickAction()
        val node = fetchSemanticsNode()
        val minPx = MIN_TOUCH_DP * node.layoutInfo.density.density - 1f
        // Material buttons draw 40 dp tall but take touches over 48 dp (minimum interactive
        // size): a smaller side must then have a touch area of exactly 48 dp.
        if (node.size.width < minPx) assertTouchWidthIsEqualTo(MIN_TOUCH_DP.dp)
        if (node.size.height < minPx) assertTouchHeightIsEqualTo(MIN_TOUCH_DP.dp)
        val bounds = node.boundsInRoot
        assertTrue("$bounds is outside the window (width $windowWidthPx)", bounds.left >= 0f && bounds.right <= windowWidthPx + 1f)
        return this
    }

    private const val MIN_TOUCH_DP = 48
}
