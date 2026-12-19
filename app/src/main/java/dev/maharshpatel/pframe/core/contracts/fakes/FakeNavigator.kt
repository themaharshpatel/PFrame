package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/** [Navigator] that records calls as text, for tests and previews. */
class FakeNavigator : Navigator {

    /** Calls in order, for example `toSettings`, `toAlbumPicker(Include)`, `back`. */
    val calls = mutableListOf<String>()

    /** Last result passed to [backWithPhotos]. */
    var lastResult: Settings.Photos? = null
        private set

    /** Emit here to simulate a picker returning to this screen. */
    val results = MutableSharedFlow<Settings.Photos>(extraBufferCapacity = 1)

    override fun toSlideshow() { calls += "toSlideshow" }
    override fun toSetup() { calls += "toSetup" }
    override fun toSettings() { calls += "toSettings" }
    override fun toAlbumPicker(mode: PickerMode, draft: Settings.Photos) { calls += "toAlbumPicker($mode)" }
    override fun toPeoplePicker(mode: PickerMode, draft: Settings.Photos) { calls += "toPeoplePicker($mode)" }
    override fun toLocation() { calls += "toLocation" }
    override fun toLogs() { calls += "toLogs" }
    override fun back() { calls += "back" }

    /** Records [result] and a `backWithPhotos` call. */
    override fun backWithPhotos(result: Settings.Photos) {
        lastResult = result
        calls += "backWithPhotos"
    }

    /** [results]. */
    override val photosResults: Flow<Settings.Photos> = results
}
