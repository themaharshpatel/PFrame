package dev.maharshpatel.pframe.slideshow

import org.junit.Assert.assertEquals
import org.junit.Test

/** F05 section 5: the pure gesture rule, as a table of start points and drags. */
class GestureRulesTest {

    // The frame: 1280x800 px at 180 dpi (density 1.125), touch slop 9 px.
    private val w = 1280f
    private val h = 800f
    private val density = 1.125f
    private val slop = 9f

    private data class Case(val x: Float, val y: Float, val dx: Float, val dy: Float, val expected: GestureAction)

    private fun dp(v: Float) = v * density

    private val cases = listOf(
        // Taps (movement within the slop).
        Case(100f, 400f, 0f, 0f, GestureAction.Previous),
        Case(426f, 400f, 5f, -5f, GestureAction.Previous),
        Case(427f, 400f, 0f, 0f, GestureAction.TogglePause),
        Case(640f, 400f, 0f, 0f, GestureAction.TogglePause),
        Case(853f, 400f, 0f, 0f, GestureAction.TogglePause),
        Case(854f, 400f, 0f, 0f, GestureAction.Next),
        Case(1270f, 790f, 8f, 8f, GestureAction.Next),
        Case(640f, 50f, 0f, 0f, GestureAction.TogglePause),
        // Swipe down from the top 15 % (120 px): needs more than 80 dp.
        Case(640f, 10f, 0f, dp(81f), GestureAction.OpenSettings),
        Case(640f, 119f, 20f, dp(81f), GestureAction.OpenSettings),
        Case(640f, 10f, 0f, dp(79f), GestureAction.None),
        Case(640f, 121f, 0f, dp(81f), GestureAction.None),
        // More horizontal than vertical is not a swipe down.
        Case(640f, 10f, dp(120f), dp(100f), GestureAction.None),
        // Upward drags never open settings.
        Case(640f, 700f, 0f, -dp(300f), GestureAction.None),
        // Lower start: needs more than 200 dp.
        Case(640f, 300f, 0f, dp(201f), GestureAction.OpenSettings),
        Case(640f, 300f, 0f, dp(199f), GestureAction.None),
        // Sideways drags do nothing.
        Case(200f, 400f, dp(300f), 0f, GestureAction.None),
    )

    @Test
    fun table() {
        for (c in cases) {
            val actual = gestureAction(c.x, c.y, c.dx, c.dy, w, h, density, slop)
            assertEquals("$c", c.expected, actual)
        }
    }
}
