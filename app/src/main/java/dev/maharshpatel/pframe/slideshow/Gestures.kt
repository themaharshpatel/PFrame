package dev.maharshpatel.pframe.slideshow

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/** What a finished gesture on the slideshow means (F05 section 5, NAV-1, NAV-2). */
enum class GestureAction {
    /** Swipe down: open settings. */
    OpenSettings,

    /** Tap in the left third: previous photo. */
    Previous,

    /** Tap in the right third: next photo now. */
    Next,

    /** Tap in the center: pause or resume. */
    TogglePause,

    /** Anything else (a sideways or upward drag, a short downward drag). */
    None,
}

/** Thresholds of the gesture rule, in dp and fractions of the screen. */
object GestureRules {
    /** A swipe down must start within this top fraction of the height. */
    const val TOP_ZONE = 0.15f

    /** Vertical drag needed for a swipe starting in the top zone. */
    const val SWIPE_DP = 80f

    /** Vertical drag needed for a swipe starting lower (forgiving rule, F05 section 5). */
    const val LONG_SWIPE_DP = 200f
}

/**
 * The pure gesture rule (F05 section 5): where the finger went down and how far it moved
 * before it lifted, to an action.
 *
 * @param startX x of the pointer down, px.
 * @param startY y of the pointer down, px.
 * @param dx total horizontal movement, px.
 * @param dy total vertical movement, px (positive is down).
 * @param width screen width, px.
 * @param height screen height, px.
 * @param density px per dp.
 * @param touchSlop movement in px up to which a gesture still counts as a tap.
 */
fun gestureAction(
    startX: Float,
    startY: Float,
    dx: Float,
    dy: Float,
    width: Float,
    height: Float,
    density: Float,
    touchSlop: Float,
): GestureAction {
    val moved = abs(dx) > touchSlop || abs(dy) > touchSlop
    if (!moved) {
        return when {
            startX < width / 3f -> GestureAction.Previous
            startX > 2f * width / 3f -> GestureAction.Next
            else -> GestureAction.TogglePause
        }
    }
    val downward = dy > 0f && abs(dy) > abs(dx)
    if (!downward) return GestureAction.None
    val fromTop = startY < height * GestureRules.TOP_ZONE
    return when {
        fromTop && dy > GestureRules.SWIPE_DP * density -> GestureAction.OpenSettings
        dy > GestureRules.LONG_SWIPE_DP * density -> GestureAction.OpenSettings
        else -> GestureAction.None
    }
}

/**
 * One pointer handler for the whole slideshow: follows each single-finger gesture from down
 * to up and reports [gestureAction] of it to [onGesture]. Touches are not consumed.
 * [onGesture] is captured once; pass a stable lambda.
 */
fun Modifier.slideshowGestures(onGesture: (GestureAction) -> Unit): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var last: Offset = down.position
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                last = change.position
                if (!change.pressed) break
            }
            val action = gestureAction(
                startX = down.position.x,
                startY = down.position.y,
                dx = last.x - down.position.x,
                dy = last.y - down.position.y,
                width = size.width.toFloat(),
                height = size.height.toFloat(),
                density = density,
                touchSlop = viewConfiguration.touchSlop,
            )
            onGesture(action)
        }
    }
