package dev.maharshpatel.pframe.app

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.json.Json

/**
 * [Navigator] bound to one back stack [entry] of [navController]. Picker drafts and results
 * travel as JSON in the entries' `SavedStateHandle`, so they survive process death.
 */
internal class NavControllerNavigator(
    private val navController: NavHostController,
    private val entry: NavBackStackEntry,
) : Navigator {

    override fun toSlideshow() = navigateClearing(Routes.SLIDESHOW)

    override fun toSetup() = navigateClearing(Routes.SETUP)

    override fun toSettings() {
        navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
    }

    override fun toAlbumPicker(mode: PickerMode, draft: Settings.Photos) = openPicker(Routes.albums(mode), draft)

    override fun toPeoplePicker(mode: PickerMode, draft: Settings.Photos) = openPicker(Routes.people(mode), draft)

    override fun toLocation() {
        navController.navigate(Routes.LOCATION) { launchSingleTop = true }
    }

    override fun toLogs() {
        navController.navigate(Routes.LOGS) { launchSingleTop = true }
    }

    override fun back() {
        // Never pop the last screen: an empty NavHost would show nothing.
        if (navController.previousBackStackEntry != null) navController.popBackStack()
    }

    override fun backWithPhotos(result: Settings.Photos) {
        navController.previousBackStackEntry?.savedStateHandle?.set(KEY_RESULT, encode(result))
        back()
    }

    override val photosResults: Flow<Settings.Photos> =
        entry.savedStateHandle.getStateFlow<String?>(KEY_RESULT, null)
            .filterNotNull()
            .mapNotNull { text ->
                entry.savedStateHandle.remove<String>(KEY_RESULT)
                decode(text)
            }

    private fun navigateClearing(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }

    private fun openPicker(route: String, draft: Settings.Photos) {
        navController.navigate(route)
        navController.currentBackStackEntry?.savedStateHandle?.set(KEY_DRAFT, encode(draft))
    }

    companion object {
        /** SavedStateHandle key of the draft handed to a picker. */
        const val KEY_DRAFT = "pframe.pickerDraft"

        /** SavedStateHandle key of the result handed back by a picker. */
        const val KEY_RESULT = "pframe.pickerResult"

        private val JSON = Json { ignoreUnknownKeys = true }

        /** JSON of [photos]. */
        fun encode(photos: Settings.Photos): String = JSON.encodeToString(Settings.Photos.serializer(), photos)

        /** Parses [text], or null if it is not a valid draft. */
        fun decode(text: String?): Settings.Photos? = text?.let {
            try {
                JSON.decodeFromString(Settings.Photos.serializer(), it)
            } catch (e: IllegalArgumentException) {
                Log.w("Navigator", "Bad picker draft", e)
                null
            }
        }
    }
}
