package dev.maharshpatel.pframe.slideshow

import dev.maharshpatel.pframe.core.model.LoadedPhoto
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.PhotoRef

/**
 * One decoded photo on screen with the pool entry it came from (the ref gives the memory
 * "years ago" value, SRC-13).
 *
 * @property ref the pool entry.
 * @property loaded the decoded sharp and background bitmaps (F04).
 */
data class SlidePhoto(val ref: PhotoRef, val loaded: LoadedPhoto)

/** Which way a frame comes in; previous-photo taps slide in from the left (F05 section 4). */
enum class SlideDirection {
    /** Next photo, from the right. */
    Forward,

    /** Previous photo, from the left. */
    Back,
}

/**
 * What is on screen (F05 section 1): one photo, or two portraits side by side (SLD-6).
 * [key] is unique per frame shown, so the screen restarts its transition for each new frame.
 */
sealed interface Frame {

    /** Unique per shown frame. */
    val key: Long

    /** Direction the frame comes in from. */
    val direction: SlideDirection

    /** Photos of the frame, left to right. */
    val photos: List<SlidePhoto>

    /** One photo fills the screen. */
    data class Single(
        val photo: SlidePhoto,
        override val key: Long,
        override val direction: SlideDirection = SlideDirection.Forward,
    ) : Frame {
        override val photos: List<SlidePhoto> get() = listOf(photo)
    }

    /** Two portrait photos, each in its half (SLD-6). */
    data class Split(
        val left: SlidePhoto,
        val right: SlidePhoto,
        override val key: Long,
        override val direction: SlideDirection = SlideDirection.Forward,
    ) : Frame {
        override val photos: List<SlidePhoto> get() = listOf(left, right)
    }
}

/** Full-screen message of the slideshow. */
sealed interface SlideMessage {

    /** The pool is empty: no photo matches the settings. */
    data object NoPhotos : SlideMessage

    /** No server is set up; the screen opens `setup`. */
    data object NotConfigured : SlideMessage

    /**
     * Nothing shown yet and the first photo is on its way.
     *
     * @property progress pool build progress 0..1, null when unknown.
     */
    data class Loading(val progress: Float?) : SlideMessage
}

/**
 * State of the slideshow screen (F05 section 1).
 *
 * @property current what is on screen.
 * @property outgoing the frame fading or sliding out, null when idle.
 * @property paused NAV-2 center tap.
 * @property offline from `PhotoPool.offlineMode`.
 * @property message full-screen message, or null.
 * @property showSwipeHint first time only (`system.setupHintShown` false).
 * @property pauseIcon the brief pause or play icon is visible (1 s).
 * @property details photo details for the info overlay, by asset id, for photos on screen.
 */
data class SlideshowUiState(
    val current: Frame? = null,
    val outgoing: Frame? = null,
    val paused: Boolean = false,
    val offline: Boolean = false,
    val message: SlideMessage? = null,
    val showSwipeHint: Boolean = false,
    val pauseIcon: Boolean = false,
    val details: Map<String, PhotoDetail> = emptyMap(),
)
