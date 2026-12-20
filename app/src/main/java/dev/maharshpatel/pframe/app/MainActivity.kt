package dev.maharshpatel.pframe.app

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * The only activity (F00 section 4): single task, hosts [PFrameNavHost].
 *
 * - Locked to landscape only in frame mode ([dev.maharshpatel.pframe.core.contracts.DeviceMode]);
 *   on phones and tablets it follows the device's rotation.
 * - Edge to edge on Android 15+, where the platform enforces it at targetSdk 35+; older
 *   Android (the frame) keeps the system bars as before.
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val deviceMode = container.deviceMode
        applyOrientation(deviceMode.frameModeActive.value)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                deviceMode.frameModeActive.collect(::applyOrientation)
            }
        }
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

    /** Reads the exact alarm permission again (the owner may have just allowed it). */
    override fun onResume() {
        super.onResume()
        container.deviceMode.refresh()
    }

    /** Reports visibility to the watchdog. */
    override fun onStop() {
        container.watchdog.setInForeground(false)
        super.onStop()
    }

    private fun applyOrientation(frameMode: Boolean) {
        val wanted = orientationFor(frameMode)
        if (requestedOrientation != wanted) requestedOrientation = wanted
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

/** Landscape in frame mode, otherwise the device's rotation. */
internal fun orientationFor(frameMode: Boolean): Int =
    if (frameMode) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
