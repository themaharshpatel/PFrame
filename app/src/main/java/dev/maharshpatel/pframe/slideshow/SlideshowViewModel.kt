package dev.maharshpatel.pframe.slideshow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.ScheduleService
import dev.maharshpatel.pframe.core.contracts.ScreenController
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.LoadedPhoto
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolState
import dev.maharshpatel.pframe.core.model.ScreenState
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.SettingsLimits
import dev.maharshpatel.pframe.core.model.Transition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

/**
 * The slideshow's one loop (F05 sections 1, 3, 7, 8): takes the next photo from the pool,
 * waits for its decode, shows it (split view for two portraits), marks it shown, prefetches
 * the next ones and waits one interval unless paused or a tap skips. Network recovery runs
 * beside it while the pool is offline.
 *
 * The loop runs between [onStart] and [onStop]; the frame on screen is kept across a stop.
 *
 * @param pool photo pool (F03).
 * @param images image loading (F04).
 * @param immich photo details for the overlay and the recovery probe (F02).
 * @param settingsRepository settings, read on every turn.
 * @param screen screen state; the loop pauses while it is `Off` (F12).
 * @param schedule tap wake during inactive hours (SCH-2).
 * @param recovery offline recovery job (section 7).
 * @param networkAvailable emits when a network becomes available; retries recovery at once.
 */
class SlideshowViewModel(
    private val pool: PhotoPool,
    private val images: ImageService,
    private val immich: ImmichRepository,
    private val settingsRepository: SettingsRepository,
    private val screen: ScreenController,
    private val schedule: ScheduleService,
    private val recovery: OfflineRecovery,
    networkAvailable: Flow<Unit>,
) : ViewModel() {

    private data class Inner(
        val current: Frame? = null,
        val outgoing: Frame? = null,
        val paused: Boolean = false,
        val pauseIcon: Boolean = false,
        val poolEmpty: Boolean = false,
        val details: Map<String, PhotoDetail> = emptyMap(),
    )

    private enum class Command { Next, Previous, Recheck }

    private enum class Turn { Shown, Wait, Retry }

    private val inner = MutableStateFlow(Inner())
    private val commands = Channel<Command>(Channel.UNLIMITED)
    private var loopJob: Job? = null
    private var recoveryJob: Job? = null
    private var outgoingJob: Job? = null
    private var pauseIconJob: Job? = null
    private var detailJob: Job? = null
    private var prefetchJob: Job? = null
    private val detailPrefetcher = DetailPrefetcher(immich)
    private var nextKey = 0L
    private val failedOnce = mutableSetOf<String>()

    @Volatile
    private var portraitWindow = false

    /** The screen state. */
    val state: StateFlow<SlideshowUiState> = combine(
        inner,
        settingsRepository.settings,
        pool.state,
        pool.offlineMode,
        ::uiState,
    ).stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        uiState(inner.value, settingsRepository.settings.value, pool.state.value, pool.offlineMode.value),
    )

    init {
        viewModelScope.launch {
            networkAvailable.collect { recovery.kick.trySend(Unit) }
        }
    }

    /** Starts (or resumes) the loop and the recovery watcher; the current frame stays. */
    fun onStart() {
        if (loopJob?.isActive != true) loopJob = viewModelScope.launch { runLoop() }
        if (recoveryJob?.isActive != true) recoveryJob = viewModelScope.launch { watchOffline() }
    }

    /**
     * The window is portrait (a phone or tablet held upright). Split view (SLD-6) is for
     * landscape windows: upright, a portrait photo fills the screen better alone. The frame
     * is always landscape. Applies from the next photo; the one on screen stays.
     */
    fun onWindow(portrait: Boolean) {
        portraitWindow = portrait
    }

    /** Stops the loop (Home pressed, screen off, settings opened). */
    fun onStop() {
        loopJob?.cancel()
        loopJob = null
        recoveryJob?.cancel()
        recoveryJob = null
    }

    /**
     * Handles a finished gesture (F05 section 5).
     *
     * @return true when the screen should open settings.
     */
    fun onGesture(action: GestureAction): Boolean {
        if (screen.state.value != ScreenState.On) {
            // SCH-2: any touch while dimmed or off wakes the screen; never navigates.
            schedule.wakeForMinutes(WAKE_MINUTES)
            return false
        }
        when (action) {
            GestureAction.OpenSettings -> {
                hideSwipeHint()
                return true
            }
            GestureAction.Previous -> commands.trySend(Command.Previous)
            GestureAction.Next -> commands.trySend(Command.Next)
            GestureAction.TogglePause -> togglePause()
            GestureAction.None -> Unit
        }
        return false
    }

    private fun uiState(i: Inner, s: Settings, poolState: PoolState, offline: Boolean): SlideshowUiState {
        val message = when {
            !s.server.isConfigured -> SlideMessage.NotConfigured
            i.poolEmpty && poolState is PoolState.Empty -> SlideMessage.NoPhotos
            i.current == null -> SlideMessage.Loading((poolState as? PoolState.Building)?.progress)
            else -> null
        }
        return SlideshowUiState(
            current = i.current,
            outgoing = i.outgoing,
            paused = i.paused,
            offline = offline,
            message = message,
            showSwipeHint = s.server.isConfigured && !s.system.setupHintShown,
            pauseIcon = i.pauseIcon,
            details = i.details,
        )
    }

    private suspend fun runLoop() {
        while (commands.tryReceive().isSuccess) Unit
        var command = if (inner.value.current == null) Command.Next else waitForTurn(retry = false)
        while (true) {
            awaitRunnable()
            val turn = try {
                if (command == Command.Previous) stepBack() else stepForward()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Turn failed", e)
                Turn.Wait
            }
            command = waitForTurn(retry = turn == Turn.Retry)
        }
    }

    /** Waits while no server is set or the screen is off (F12 black layer or root sleep). */
    private suspend fun awaitRunnable() {
        settingsRepository.settings.first { it.server.isConfigured }
        screen.state.first { it != ScreenState.Off }
    }

    /**
     * Waits one interval (or forever while paused) for the next turn; a tap ends the wait at
     * once. With [retry] (no photo could be taken) a pool state change also ends it.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun waitForTurn(retry: Boolean): Command = coroutineScope {
        val poolChanged = if (retry) async { pool.state.drop(1).first() } else null
        try {
            var command: Command
            do {
                val ms = intervalMs()
                command = select {
                    commands.onReceive { it }
                    poolChanged?.onAwait { Command.Next }
                    if (!inner.value.paused) onTimeout(ms) { Command.Next }
                }
            } while (command == Command.Recheck)
            command
        } finally {
            poolChanged?.cancel()
        }
    }

    private fun intervalMs(): Long =
        settingsRepository.settings.value.slideshow.intervalSec.coerceIn(SettingsLimits.INTERVAL_SEC) * 1000L

    /** Section 3: next ref, decode (404 drops and tries again, max 5), optional split. */
    private suspend fun stepForward(): Turn {
        var attempt = 0
        var hiddenSkips = 0
        while (attempt < MAX_TRIES) {
            // NFR-5: the very first frame prefers a photo that is already cached.
            val firstFrame = attempt == 0 && hiddenSkips == 0 && inner.value.current == null
            val ref = (if (firstFrame) pool.nextCached() else null) ?: pool.next()
            if (ref == null) {
                val empty = pool.state.value is PoolState.Empty
                inner.update { it.copy(poolEmpty = empty) }
                return Turn.Retry
            }
            // Skipped photos do not use up a load attempt, up to a bound.
            if (hiddenSkips < MAX_HIDDEN_SKIPS && showsHiddenPerson(ref)) {
                hiddenSkips++
                pool.drop(ref.id)
                continue
            }
            attempt++
            when (val result = images.load(ref)) {
                is Outcome.Ok -> {
                    show(buildFrame(ref, result.value), SlideDirection.Forward)
                    return Turn.Shown
                }
                is Outcome.Err -> if (!handleLoadFailure(ref, result.failure)) return Turn.Wait
            }
        }
        return Turn.Wait
    }

    /**
     * True when [skipHiddenPeople][Settings.Photos.skipHiddenPeople] is on and [ref] shows a person
     * hidden in Immich. Uses the cached photo details; if they cannot be loaded (offline), the
     * photo is shown.
     */
    private suspend fun showsHiddenPerson(ref: PhotoRef): Boolean {
        if (!settingsRepository.settings.value.photos.skipHiddenPeople) return false
        val hidden = (immich.detail(ref.id) as? Outcome.Ok)?.value?.hasHiddenPerson == true
        if (hidden) Log.i(TAG, "Skipping ${ref.id}: shows a hidden person")
        return hidden
    }

    /** Previous photo from the back stack, skipping photos already on screen (split view). */
    private suspend fun stepBack(): Turn {
        val onScreen = inner.value.current?.photos?.map { it.ref.id }.orEmpty().toSet()
        var ref = pool.previous() ?: return Turn.Wait
        var skips = 0
        while (ref.id in onScreen && skips < onScreen.size) {
            ref = pool.previous() ?: return Turn.Wait
            skips++
        }
        return when (val result = images.load(ref)) {
            is Outcome.Ok -> {
                show(Frame.Single(SlidePhoto(ref, result.value), nextKey++, SlideDirection.Back), SlideDirection.Back)
                Turn.Shown
            }
            is Outcome.Err -> {
                handleLoadFailure(ref, result.failure)
                Turn.Wait
            }
        }
    }

    /**
     * Drops a photo that is gone (404) or that failed to decode twice.
     *
     * @return true when the photo was dropped and the next one may be tried in this turn.
     */
    private suspend fun handleLoadFailure(ref: PhotoRef, failure: Failure): Boolean {
        val undecodable = failure is Failure.BadResponse || failure is Failure.Unknown
        val drop = failure == Failure.NotFound || (undecodable && !failedOnce.add(ref.id))
        if (!drop) return false
        Log.w(TAG, "Dropping ${ref.id}: ${failure.javaClass.simpleName}")
        failedOnce.remove(ref.id)
        pool.drop(ref.id)
        return true
    }

    /** Split view (SLD-6) when [photo] is portrait and a portrait follows within 10. */
    private suspend fun buildFrame(ref: PhotoRef, photo: LoadedPhoto): Frame {
        val first = SlidePhoto(ref, photo)
        val single = Frame.Single(first, nextKey++)
        if (!settingsRepository.settings.value.slideshow.splitPortraits || !photo.isPortrait || portraitWindow) {
            return single
        }
        val candidate = pool.peekNext(SPLIT_LOOKAHEAD)
            .firstOrNull { it.id != ref.id && it.isPortraitBySize && !showsHiddenPerson(it) }
            ?: return single
        val second = when (val result = images.load(candidate)) {
            is Outcome.Ok -> result.value
            is Outcome.Err -> {
                if (result.failure == Failure.NotFound) pool.drop(candidate.id)
                return single
            }
        }
        if (!second.isPortrait) return single
        return Frame.Split(first, SlidePhoto(candidate, second), single.key)
    }

    private suspend fun show(frame: Frame, direction: SlideDirection) {
        val settings = settingsRepository.settings.value
        val instant = settings.slideshow.transition == Transition.None
        val ids = frame.photos.map { it.ref.id }.toSet()
        inner.update { old ->
            old.copy(
                current = frame,
                outgoing = if (instant) null else old.current,
                poolEmpty = false,
                details = old.details.filterKeys { it in ids },
            )
        }
        Log.d(TAG, "Showing ${ids.joinToString()} ($direction)")
        frame.photos.forEach { failedOnce.remove(it.ref.id) }
        if (!instant) dropOutgoingAfter(frame.key, settings.slideshow.transitionMs.toLong())
        for (id in ids) pool.markShown(id)
        loadDetails(frame, settings.overlays)
        images.prefetch(pool.peekNext(PREFETCH))
        prefetchDetails(ids)
    }

    /** Loads the details of the next photos ahead of time (see [DetailPrefetcher]). */
    private fun prefetchDetails(shown: Set<String>) {
        val settings = settingsRepository.settings.value
        val o = settings.overlays
        val needed = settings.photos.skipHiddenPeople ||
            o.photoDate || o.photoPlace || o.photoPeople || o.photoDescription
        if (!needed) return
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            detailPrefetcher.topUp(pool.peekNext(detailPrefetcher.batch), shown)
        }
    }

    /** The outgoing frame is drawn under the incoming one until its transition ends. */
    private fun dropOutgoingAfter(key: Long, ms: Long) {
        outgoingJob?.cancel()
        outgoingJob = viewModelScope.launch {
            delay(ms)
            inner.update { if (it.current?.key == key) it.copy(outgoing = null) else it }
        }
    }

    private fun loadDetails(frame: Frame, overlays: Settings.Overlays) {
        detailJob?.cancel()
        val wanted = overlays.photoDate || overlays.photoPlace || overlays.photoPeople || overlays.photoDescription
        if (!wanted) return
        detailJob = viewModelScope.launch {
            for (photo in frame.photos) {
                val id = photo.ref.id
                if (id in inner.value.details) continue
                val detail = (immich.detail(id) as? Outcome.Ok)?.value ?: continue
                inner.update { if (it.current?.key == frame.key) it.copy(details = it.details + (id to detail)) else it }
            }
        }
    }

    private fun togglePause() {
        inner.update { it.copy(paused = !it.paused, pauseIcon = true) }
        commands.trySend(Command.Recheck)
        pauseIconJob?.cancel()
        pauseIconJob = viewModelScope.launch {
            delay(PAUSE_ICON_MS)
            inner.update { it.copy(pauseIcon = false) }
        }
    }

    private fun hideSwipeHint() {
        if (settingsRepository.settings.value.system.setupHintShown) return
        viewModelScope.launch {
            settingsRepository.update { it.copy(system = it.system.copy(setupHintShown = true)) }
        }
    }

    /** Runs [OfflineRecovery] while the pool is offline; rebuilds a stale pool once it ends. */
    private suspend fun watchOffline() {
        var pending = false
        pool.offlineMode.collectLatest { offline ->
            if (offline) {
                pending = true
                recovery.recover()
                pending = false
            } else if (pending) {
                // Offline mode ended through another successful call before our probe.
                pending = false
                recovery.onRecovered()
            }
        }
    }

    private companion object {
        const val TAG = "Slideshow"
        const val MAX_TRIES = 5

        /** Photos of hidden people skipped in one turn before showing whatever comes next. */
        const val MAX_HIDDEN_SKIPS = 20
        const val SPLIT_LOOKAHEAD = 10
        const val PREFETCH = 3
        const val PAUSE_ICON_MS = 1_000L
        const val WAKE_MINUTES = 5
    }
}
