package dev.maharshpatel.pframe.slideshow

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.app.Routes
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.ui.PlaceholderLinks
import dev.maharshpatel.pframe.core.ui.PlaceholderScreen

/**
 * Route `slideshow` (F05). Builds its ViewModel from [container] with
 * `viewModel(factory = viewModelFactory { initializer { ... } })`.
 * Back is already ignored on this route by `PFrameNavHost` (OQ-4).
 *
 * F00 placeholder; F05 replaces the body.
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 */
@Composable
fun SlideshowScreen(container: AppContainer, navigator: Navigator) {
    PlaceholderScreen(Routes.SLIDESHOW, detail = stringResource(R.string.slideshow_placeholder)) {
        PlaceholderLinks(listOf("settings" to navigator::toSettings, "setup" to navigator::toSetup))
    }
}
