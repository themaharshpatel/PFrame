package dev.maharshpatel.pframe.pickers

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.app.Routes
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.ui.PlaceholderLinks
import dev.maharshpatel.pframe.core.ui.PlaceholderScreen

/**
 * Route `settings/albums?mode=` (F10): album picker. Done returns the edited draft with
 * [Navigator.backWithPhotos]; Back cancels with [Navigator.back].
 *
 * F00 placeholder; F10 replaces the body.
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 * @param mode include or exclude.
 * @param draft photo-source draft of the screen that opened the picker.
 */
@Composable
fun AlbumPickerScreen(container: AppContainer, navigator: Navigator, mode: PickerMode, draft: Settings.Photos) {
    PlaceholderScreen(Routes.albums(mode), detail = stringResource(R.string.pickers_albums_placeholder)) {
        PlaceholderLinks(listOf("done" to { navigator.backWithPhotos(draft) }, "back" to navigator::back))
    }
}

/**
 * Route `settings/people?mode=` (F10): people picker. Same result rules as
 * [AlbumPickerScreen].
 *
 * F00 placeholder; F10 replaces the body.
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 * @param mode include or exclude.
 * @param draft photo-source draft of the screen that opened the picker.
 */
@Composable
fun PeoplePickerScreen(container: AppContainer, navigator: Navigator, mode: PickerMode, draft: Settings.Photos) {
    PlaceholderScreen(Routes.people(mode), detail = stringResource(R.string.pickers_people_placeholder)) {
        PlaceholderLinks(listOf("done" to { navigator.backWithPhotos(draft) }, "back" to navigator::back))
    }
}
