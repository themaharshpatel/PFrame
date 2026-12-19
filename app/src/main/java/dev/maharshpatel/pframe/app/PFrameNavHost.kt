package dev.maharshpatel.pframe.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.pickers.AlbumPickerScreen
import dev.maharshpatel.pframe.pickers.PeoplePickerScreen
import dev.maharshpatel.pframe.settings.LogViewerScreen
import dev.maharshpatel.pframe.settings.SettingsScreen
import dev.maharshpatel.pframe.setup.SetupScreen
import dev.maharshpatel.pframe.slideshow.SlideshowScreen
import dev.maharshpatel.pframe.weather.LocationScreen

/**
 * Every top-level route and its screen (F00 section 4). Each screen gets [container] and a
 * [Navigator] bound to its own back stack entry. Frozen after F00: features change their
 * screen composables, not this file.
 *
 * @param navController controller owned by `MainActivity`.
 * @param startDestination [Routes.SLIDESHOW] or [Routes.SETUP].
 * @param container app dependencies.
 * @param modifier modifier for the host.
 */
@Composable
fun PFrameNavHost(
    navController: NavHostController,
    startDestination: String,
    container: AppContainer,
    modifier: Modifier = Modifier,
) {
    NavHost(navController = navController, startDestination = startDestination, modifier = modifier) {
        composable(Routes.SETUP) { entry ->
            SetupScreen(container, rememberNavigator(navController, entry))
        }
        composable(Routes.SLIDESHOW) { entry ->
            // OQ-4: Back on the slideshow does nothing (F11 section 4).
            BackHandler(enabled = true) {}
            SlideshowScreen(container, rememberNavigator(navController, entry))
        }
        composable(Routes.SETTINGS) { entry ->
            SettingsScreen(container, rememberNavigator(navController, entry))
        }
        composable(Routes.ALBUMS_PATTERN, arguments = listOf(modeArgument())) { entry ->
            AlbumPickerScreen(
                container,
                rememberNavigator(navController, entry),
                Routes.parseMode(entry.arguments?.getString(Routes.ARG_MODE)),
                rememberDraft(entry, container),
            )
        }
        composable(Routes.PEOPLE_PATTERN, arguments = listOf(modeArgument())) { entry ->
            PeoplePickerScreen(
                container,
                rememberNavigator(navController, entry),
                Routes.parseMode(entry.arguments?.getString(Routes.ARG_MODE)),
                rememberDraft(entry, container),
            )
        }
        composable(Routes.LOCATION) { entry ->
            LocationScreen(container, rememberNavigator(navController, entry))
        }
        composable(Routes.LOGS) { entry ->
            LogViewerScreen(container, rememberNavigator(navController, entry))
        }
    }
}

private fun modeArgument() = navArgument(Routes.ARG_MODE) {
    type = NavType.StringType
    defaultValue = Routes.modeArg(dev.maharshpatel.pframe.core.model.PickerMode.Include)
}

@Composable
private fun rememberNavigator(navController: NavHostController, entry: NavBackStackEntry): Navigator =
    remember(navController, entry) { NavControllerNavigator(navController, entry) }

/** The draft handed to a picker, or the saved photo settings if it was opened without one. */
@Composable
private fun rememberDraft(entry: NavBackStackEntry, container: AppContainer): Settings.Photos =
    remember(entry) {
        NavControllerNavigator.decode(entry.savedStateHandle.get<String>(NavControllerNavigator.KEY_DRAFT))
            ?: container.settingsRepository.settings.value.photos
    }
