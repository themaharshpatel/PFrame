package dev.maharshpatel.pframe.core.ui

import androidx.compose.ui.tooling.preview.Preview

/**
 * Preview at the frame's size: 1280x800 px at 180 dpi (F00 section 8). Use on every screen
 * preview: `@FramePreview @Composable fun MyScreenPreview() { PFrameTheme { ... } }`.
 */
@Preview(name = "Frame 1280x800", device = FRAME_DEVICE, showBackground = true, backgroundColor = 0xFF000000)
annotation class FramePreview

/** Preview on a phone held upright (Compact). */
@Preview(name = "Phone portrait", device = PHONE_DEVICE, showBackground = true, backgroundColor = 0xFF000000)
annotation class PhonePreview

/** Preview on a tablet held upright (Medium). */
@Preview(name = "Tablet portrait", device = TABLET_DEVICE, showBackground = true, backgroundColor = 0xFF000000)
annotation class TabletPreview

/** Previews on the frame, a phone and a tablet. Use on every screen preview. */
@Preview(name = "Frame 1280x800", device = FRAME_DEVICE, showBackground = true, backgroundColor = 0xFF000000)
@Preview(name = "Phone portrait", device = PHONE_DEVICE, showBackground = true, backgroundColor = 0xFF000000)
@Preview(name = "Tablet portrait", device = TABLET_DEVICE, showBackground = true, backgroundColor = 0xFF000000)
annotation class AllScreensPreview

/** Device spec string of the frame for `@Preview(device = ...)`. */
const val FRAME_DEVICE = "spec:width=1138dp,height=711dp,dpi=180"

/** A typical phone held upright. */
const val PHONE_DEVICE = "spec:width=411dp,height=891dp,dpi=420"

/** A typical tablet held upright. */
const val TABLET_DEVICE = "spec:width=800dp,height=1280dp,dpi=240"

/** Robolectric qualifiers of the frame (also the default in `robolectric.properties`). */
const val FRAME_QUALIFIERS = "w1138dp-h711dp-land"

/** Robolectric qualifiers of [PHONE_DEVICE]. */
const val PHONE_QUALIFIERS = "w411dp-h891dp-port"

/** Robolectric qualifiers of [PHONE_DEVICE] on its side. */
const val PHONE_LANDSCAPE_QUALIFIERS = "w891dp-h411dp-land"

/** Robolectric qualifiers of [TABLET_DEVICE]. */
const val TABLET_QUALIFIERS = "w800dp-h1280dp-port"
