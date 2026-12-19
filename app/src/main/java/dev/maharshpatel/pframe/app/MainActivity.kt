package dev.maharshpatel.pframe.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * The only activity (F00 section 4): single task, landscape, hosts [PFrameNavHost].
 *
 * - Shows black until settings are read once, then starts at `slideshow` if a server is
 *   configured, else at `setup`.
 * - A HOME intent while running (PFrame is the Home app) returns to the slideshow (F11).
 * - Tells F11's [dev.maharshpatel.pframe.core.contracts.AppWatchdog] when it is visible and
 *   when the owner leaves with Home.
 */
class MainActivity : ComponentActivity() {

    private val container: AppContainer get() = (application as PFrameApp).container
    private val homePresses = Channel<Unit>(Channel.CONFLATED)

    /** Sets the Compose content. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PFrameTheme {
                PFrameRoot(container, homePresses)
            }
        }
    }

    /** A HOME intent returns to the slideshow. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePresses.trySend(Unit)
    }

    /** Reports visibility to the watchdog. */
    override fun onStart() {
        super.onStart()
        container.watchdog.setInForeground(true)
    }

    /** Reports visibility to the watchdog. */
    override fun onStop() {
        container.watchdog.setInForeground(false)
        super.onStop()
    }

    /** The owner pressed Home (or otherwise left on purpose). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        container.watchdog.onUserLeaveHint()
    }
}

@Composable
private fun PFrameRoot(container: AppContainer, homePresses: Channel<Unit>) {
    var start by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val settings = container.settingsRepository.firstLoaded()
        start = Routes.start(settings.server.isConfigured)
        Log.i("MainActivity", "Start route ${start}")
    }
    val startRoute = start
    if (startRoute == null) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    val navController = rememberNavController()
    LaunchedEffect(navController) {
        homePresses.receiveAsFlow().collect { goToSlideshow(navController) }
    }
    PFrameNavHost(navController, startRoute, container, Modifier.fillMaxSize().background(Color.Black))
}

private fun goToSlideshow(navController: NavHostController) {
    if (navController.currentDestination?.route == Routes.SLIDESHOW) return
    navController.navigate(Routes.SLIDESHOW) {
        popUpTo(navController.graph.id) { inclusive = true }
        launchSingleTop = true
    }
}
