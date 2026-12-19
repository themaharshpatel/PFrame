package dev.maharshpatel.pframe.overlays

import androidx.compose.ui.graphics.ImageBitmap
import dev.maharshpatel.pframe.core.model.PhotoDetail

/**
 * What the info overlay shows (F06 section 1): one photo, or two in split view.
 * F05 builds it for the photos on screen.
 */
sealed interface OverlayDetails {

    /** One photo fills the screen. */
    data class Single(val photo: OverlayPhoto) : OverlayDetails

    /** Two portrait photos side by side (SLD-6); each gets its own info block. */
    data class Split(val left: OverlayPhoto, val right: OverlayPhoto) : OverlayDetails
}

/**
 * One photo's info for the overlay.
 *
 * @property detail details from `ImmichRepository.detail(id)`, null until loaded. The info
 *   block fades in when it arrives.
 * @property yearsAgo the "N years ago" memory value from `yearsAgo(ref, today)` (F00), null
 *   when the photo is not a memory. 0 is hidden.
 * @property background the photo's blurred background bitmap from F04
 *   (`LoadedPhoto.background`), used by [dev.maharshpatel.pframe.core.model.OverlayStyle.Blur]
 *   panels. Assumed drawn by F05 with crop scaling over the photo's area (the whole screen,
 *   or its half in split view). When null, Blur panels look like Solid panels.
 */
data class OverlayPhoto(
    val detail: PhotoDetail?,
    val yearsAgo: Int?,
    val background: ImageBitmap? = null,
)
