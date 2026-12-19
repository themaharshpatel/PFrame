package dev.maharshpatel.pframe.core.contracts

import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.Flow

/**
 * Navigation between the top-level routes (F00 section 4). `PFrameNavHost` gives every screen
 * its own instance, bound to that screen's back stack entry. Screens never touch the
 * `NavController` directly.
 *
 * Picker results: a screen that opens a picker passes its current photo-source draft; the
 * picker returns the edited draft with [backWithPhotos], and the opening screen receives it
 * from [photosResults].
 */
interface Navigator {

    /** Opens the slideshow and clears the back stack. */
    fun toSlideshow()

    /** Opens first-run setup and clears the back stack. */
    fun toSetup()

    /** Opens settings on top of the slideshow. */
    fun toSettings()

    /** Opens the album picker (`settings/albums?mode=`) with the caller's [draft]. */
    fun toAlbumPicker(mode: PickerMode, draft: Settings.Photos)

    /** Opens the people picker (`settings/people?mode=`) with the caller's [draft]. */
    fun toPeoplePicker(mode: PickerMode, draft: Settings.Photos)

    /** Opens the city search (`settings/location`). */
    fun toLocation()

    /** Opens the log viewer (`settings/logs`). */
    fun toLogs()

    /** Goes back one screen. */
    fun back()

    /** Goes back one screen and hands [result] to it (see [photosResults]). */
    fun backWithPhotos(result: Settings.Photos)

    /** Photo-source drafts returned to this screen by a picker, each delivered once. */
    val photosResults: Flow<Settings.Photos>
}
