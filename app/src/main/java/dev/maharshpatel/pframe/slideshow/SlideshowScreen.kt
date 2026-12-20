package dev.maharshpatel.pframe.slideshow

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.model.FitMode
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.Transition
import dev.maharshpatel.pframe.core.model.WeatherNow
import dev.maharshpatel.pframe.core.model.yearsAgo
import dev.maharshpatel.pframe.core.ui.LocalWindowSize
import dev.maharshpatel.pframe.overlays.OverlayDetails
import dev.maharshpatel.pframe.overlays.OverlayLayer
import dev.maharshpatel.pframe.overlays.OverlayPhoto
import dev.maharshpatel.pframe.overlays.slideshowSafeInsets
import dev.maharshpatel.pframe.schedule.BrightnessEffect
import dev.maharshpatel.pframe.schedule.InactiveBlackLayer
import java.time.ZonedDateTime

/** Test tags of the slideshow parts. */
object SlideshowTags {
    /** The root box with the gesture handler. */
    const val ROOT = "slideshow_root"

    /** The offline mark. */
    const val OFFLINE = "slideshow_offline"

    /** The swipe-down hint. */
    const val HINT = "slideshow_hint"

    /** The full-screen message. */
    const val MESSAGE = "slideshow_message"

    /** The pause or play icon. */
    const val PAUSE_ICON = "slideshow_pause_icon"
}

/** Black gap between the two halves of split view (SLD-6). */
private val SplitGap = 8.dp

/** Distance of the offline mark from the screen edge; insets only push the marks in beyond it. */
private val StatusEdge = 16.dp

/**
 * Route `slideshow` (F05): the full-screen slideshow with overlays, gestures, immersive mode
 * and F12's brightness and black layer. Back is ignored on this route by `PFrameNavHost` (OQ-4).
 *
 * Without a configured server nothing else is created (no pool, no loop): the screen shows
 * "No server is set up" and any touch opens `setup`. If the server stops being configured
 * while this screen is shown, it opens `setup` by itself (F05 section 8).
 *
 * @param container app dependencies, read only to build the ViewModel and to collect the
 *   clock, weather and settings for the overlays.
 * @param navigator navigation for this screen.
 */
@Composable
fun SlideshowScreen(container: AppContainer, navigator: Navigator) {
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle()
    val configured = settings.server.isConfigured
    var seenConfigured by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(configured) {
        if (configured) {
            seenConfigured = true
        } else if (seenConfigured) {
            navigator.toSetup()
        }
    }
    ImmersiveEffect()
    if (configured) {
        RunningSlideshow(container, navigator, settings)
    } else {
        val currentNavigator by rememberUpdatedState(navigator)
        val onGesture = remember { { _: GestureAction -> currentNavigator.toSetup() } }
        SlideshowContent(
            state = SlideshowUiState(message = SlideMessage.NotConfigured),
            settings = settings,
            now = container.appClock.now(),
            weather = null,
            onGesture = onGesture,
        )
    }
}

@Composable
private fun RunningSlideshow(container: AppContainer, navigator: Navigator, settings: Settings) {
    val appContext = LocalContext.current.applicationContext
    val vm: SlideshowViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                SlideshowViewModel(
                    pool = container.photoPool,
                    images = container.imageService,
                    immich = container.immichRepository,
                    settingsRepository = container.settingsRepository,
                    screen = container.screenController,
                    schedule = container.scheduleService,
                    recovery = OfflineRecovery(
                        container.photoPool,
                        container.immichRepository,
                        container.settingsRepository,
                        container.appClock,
                    ),
                    networkAvailable = networkAvailableFlow(appContext),
                )
            }
        },
    )
    val now by container.appClock.ticks.collectAsStateWithLifecycle(initialValue = container.appClock.now())
    val weather by container.weatherRepository.now.collectAsStateWithLifecycle()
    BrightnessEffect(container)
    val currentNavigator by rememberUpdatedState(navigator)
    SlideshowRunner(
        vm = vm,
        settings = settings,
        now = now,
        weather = weather,
        onOpenSettings = { currentNavigator.toSettings() },
    ) {
        InactiveBlackLayer(container.screenController)
    }
}

/**
 * Runs [vm]'s loop while the screen is started and draws it. The ViewModel outlives a
 * rotation (activity recreation), so the photo on screen stays and the pool is not advanced:
 * the loop stops with the old activity and resumes with the new one, waiting a full interval.
 *
 * @param onOpenSettings called when a gesture asks for settings.
 * @param topLayer drawn above everything (F12's black layer).
 */
@Composable
internal fun SlideshowRunner(
    vm: SlideshowViewModel,
    settings: Settings,
    now: ZonedDateTime,
    weather: WeatherNow?,
    onOpenSettings: () -> Unit,
    topLayer: @Composable () -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val portraitWindow = LocalWindowSize.current.isPortrait
    // Before the start effect below (effects run in order), so the first turn already knows it.
    DisposableEffect(vm, portraitWindow) {
        vm.onWindow(portrait = portraitWindow)
        onDispose { }
    }
    LifecycleStartEffect(vm) {
        vm.onStart()
        onStopOrDispose { vm.onStop() }
    }
    val currentOpenSettings by rememberUpdatedState(onOpenSettings)
    val onGesture = remember(vm) {
        { action: GestureAction -> if (vm.onGesture(action)) currentOpenSettings() }
    }
    SlideshowContent(
        state = state,
        settings = settings,
        now = now,
        weather = weather,
        onGesture = onGesture,
        topLayer = topLayer,
    )
}

/**
 * The slideshow's layers (F05 section 2), without the ViewModel, for tests and previews.
 *
 * @param state what to show.
 * @param settings slideshow and overlay settings.
 * @param now current time for the clock and the memory label.
 * @param weather current weather for the overlay.
 * @param onGesture finished gestures (pass a stable lambda).
 * @param topLayer drawn above everything (F12's black layer); touches still reach [onGesture].
 */
@Composable
fun SlideshowContent(
    state: SlideshowUiState,
    settings: Settings,
    now: ZonedDateTime,
    weather: WeatherNow?,
    onGesture: (GestureAction) -> Unit,
    modifier: Modifier = Modifier,
    topLayer: @Composable () -> Unit = {},
) {
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag(SlideshowTags.ROOT)
            .slideshowGestures(onGesture),
    ) {
        val slideshow = settings.slideshow
        state.outgoing?.let { outgoing ->
            key(outgoing.key) { FrameView(outgoing, slideshow.fitMode, Modifier.fillMaxSize()) }
        }
        state.current?.let { current ->
            key(current.key) {
                IncomingFrame(
                    frame = current,
                    fitMode = slideshow.fitMode,
                    transition = slideshow.transition,
                    durationMs = slideshow.transitionMs,
                    animate = state.outgoing != null,
                )
            }
            OverlayLayer(
                settings = settings.overlays,
                units = settings.weather.units,
                now = now,
                weather = weather,
                details = overlayDetails(current, state, now),
            )
        }
        StatusLayer(state)
        topLayer()
    }
}

private fun overlayDetails(frame: Frame, state: SlideshowUiState, now: ZonedDateTime): OverlayDetails {
    val today = now.toLocalDate()
    fun photo(p: SlidePhoto) = OverlayPhoto(state.details[p.ref.id], yearsAgo(p.ref, today), p.loaded.background)
    return when (frame) {
        is Frame.Single -> OverlayDetails.Single(photo(frame.photo))
        is Frame.Split -> OverlayDetails.Split(photo(frame.left), photo(frame.right))
    }
}

/**
 * The incoming frame (SLD-3): alpha or translation animate in the draw phase only through
 * `graphicsLayer`, so the bitmaps are not recomposed per animation frame (NFR-4).
 */
@Composable
private fun IncomingFrame(frame: Frame, fitMode: FitMode, transition: Transition, durationMs: Int, animate: Boolean) {
    val progress = remember { Animatable(if (animate && transition != Transition.None) 0f else 1f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = durationMs, easing = LinearEasing))
    }
    val sign = if (frame.direction == SlideDirection.Forward) 1f else -1f
    FrameView(
        frame = frame,
        fitMode = fitMode,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                when (transition) {
                    Transition.Crossfade -> alpha = progress.value
                    Transition.Slide -> translationX = (1f - progress.value) * size.width * sign
                    Transition.None -> Unit
                }
            },
    )
}

/** One frame: a photo over its blurred background, or two halves in split view (SLD-4, SLD-6). */
@Composable
private fun FrameView(frame: Frame, fitMode: FitMode, modifier: Modifier) {
    when (frame) {
        is Frame.Single -> PhotoView(
            photo = frame.photo,
            fit = fitMode == FitMode.FitBlur,
            background = fitMode == FitMode.FitBlur,
            modifier = modifier,
        )
        is Frame.Split -> Row(modifier.background(Color.Black)) {
            PhotoView(frame.left, fit = true, background = true, modifier = Modifier.weight(1f).fillMaxHeight())
            Spacer(Modifier.width(SplitGap))
            PhotoView(frame.right, fit = true, background = true, modifier = Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun PhotoView(photo: SlidePhoto, fit: Boolean, background: Boolean, modifier: Modifier) {
    Box(modifier.clipToBounds().background(Color.Black)) {
        val blurred = photo.loaded.background
        if (background && blurred != null) {
            Image(blurred, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Image(
            bitmap = photo.loaded.sharp,
            contentDescription = null,
            contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Offline mark, pause icon, messages and the swipe hint (layer 4). */
@Composable
private fun StatusLayer(state: SlideshowUiState) {
    // Keep the marks out of cutouts and gesture areas, beyond their own 16 dp from the edge.
    val safe = slideshowSafeInsets().exclude(WindowInsets(StatusEdge, StatusEdge, StatusEdge, StatusEdge))
    Box(Modifier.fillMaxSize().windowInsetsPadding(safe)) {
        if (state.offline) {
            Icon(
                painter = painterResource(R.drawable.slideshow_cloud_off),
                contentDescription = stringResource(R.string.slideshow_offline),
                tint = Color.White.copy(alpha = 0.4f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(24.dp)
                    .testTag(SlideshowTags.OFFLINE),
            )
        }
        if (state.showSwipeHint) {
            Text(
                text = stringResource(R.string.slideshow_swipe_hint),
                color = Color.White,
                fontSize = 20.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .testTag(SlideshowTags.HINT),
            )
        }
        state.message?.let { Message(it, Modifier.align(Alignment.Center)) }
        if (state.pauseIcon) {
            Icon(
                painter = painterResource(if (state.paused) R.drawable.slideshow_pause else R.drawable.slideshow_play),
                contentDescription = stringResource(if (state.paused) R.string.slideshow_paused else R.string.slideshow_playing),
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(112.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .padding(24.dp)
                    .testTag(SlideshowTags.PAUSE_ICON),
            )
        }
    }
}

@Composable
private fun Message(message: SlideMessage, modifier: Modifier) {
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(32.dp)
            .testTag(SlideshowTags.MESSAGE),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (message) {
            SlideMessage.NoPhotos -> {
                Text(stringResource(R.string.slideshow_no_photos), color = Color.White, fontSize = 28.sp)
                Text(
                    stringResource(R.string.slideshow_no_photos_detail),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            SlideMessage.NotConfigured ->
                Text(stringResource(R.string.slideshow_not_configured), color = Color.White, fontSize = 24.sp)
            is SlideMessage.Loading -> {
                CircularProgressIndicator(color = Color.White)
                val text = message.progress?.let {
                    stringResource(R.string.slideshow_loading_progress, (it * 100).toInt().coerceIn(0, 100))
                } ?: stringResource(R.string.slideshow_loading)
                Text(text, color = Color.White, fontSize = 20.sp, modifier = Modifier.padding(top = 16.dp))
            }
        }
    }
}
