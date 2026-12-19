package dev.maharshpatel.pframe.core.ui

import androidx.compose.ui.tooling.preview.Preview

/**
 * Preview at the frame's size: 1280x800 px at 180 dpi (F00 section 8). Use on every screen
 * preview: `@FramePreview @Composable fun MyScreenPreview() { PFrameTheme { ... } }`.
 */
@Preview(name = "Frame 1280x800", device = FRAME_DEVICE, showBackground = true, backgroundColor = 0xFF000000)
annotation class FramePreview

/** Device spec string of the frame for `@Preview(device = ...)`. */
const val FRAME_DEVICE = "spec:width=1138dp,height=711dp,dpi=180"
