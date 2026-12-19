package dev.maharshpatel.pframe.weather

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.app.Routes
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.ui.PlaceholderLinks
import dev.maharshpatel.pframe.core.ui.PlaceholderScreen

/**
 * Route `settings/location` (F07): city search and coordinates. F07 also exposes the inner
 * content as a composable that F08 embeds in setup.
 *
 * F00 placeholder; F07 replaces the body.
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 */
@Composable
fun LocationScreen(container: AppContainer, navigator: Navigator) {
    PlaceholderScreen(Routes.LOCATION, detail = stringResource(R.string.weather_location_placeholder)) {
        PlaceholderLinks(listOf("back" to navigator::back))
    }
}
