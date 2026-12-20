package dev.maharshpatel.pframe.settings

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import dev.maharshpatel.pframe.core.contracts.AppWatchdog
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.model.FrameMode
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.pickers.MatchCountState
import dev.maharshpatel.pframe.pickers.SourcesPanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime
import android.provider.Settings as AndroidSettings

/**
 * Dedicated frame mode and Exact timing rows (phones and tablets, 2026-12-20): kiosk rows only
 * in frame mode, root rows only with root (Grant also when frame mode is On), and the Exact
 * timing row only on Android 12+, opening Android's page after telling the watchdog.
 */
@RunWith(RobolectricTestRunner::class)
class SettingsDeviceModeTest {

    @get:Rule
    val compose = createComposeRule()

    private val now = ZonedDateTime.of(2026, 12, 20, 9, 0, 0, 0, ZoneId.of("Europe/London"))
    private val kioskRows = listOf("start_on_boot", "autostart", "boot_delay", "restart_after_crash", "use_as_home", "open_home_chooser")

    private fun fixture(settings: Settings = CONFIGURED) =
        SettingsFixture(settings, Dispatchers.Unconfined, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))

    private fun show(f: SettingsFixture, vm: SettingsViewModel = f.vm, group: SettingsGroup = SettingsGroup.System) {
        compose.setContent {
            PFrameTheme {
                SettingsContent(
                    vm = vm,
                    platform = f.platform,
                    now = now,
                    weather = null,
                    onOpenLocation = {},
                    onViewLog = {},
                    onFinish = {},
                    sourcesPanel = { photos, onChange -> SourcesPanel(photos, onChange, { _, _ -> }, MatchCountState(count = 12), {}) },
                )
            }
        }
        compose.onNodeWithTag(SettingsTags.group(group)).performClick()
        compose.waitForIdle()
    }

    private fun row(id: String) = compose.onNodeWithTag(SettingsTags.row(id), useUnmergedTree = true)

    @Test
    fun theFrameShowsEveryRowAsBefore() {
        val f = fixture()
        show(f)
        row("frame_mode").assertExists()
        compose.onNodeWithText("Active now: starts on boot, stays on top, landscape · Auto turns it on when root is granted").assertExists()
        (kioskRows + "root_status").forEach { row(it).assertExists() }
    }

    @Test
    fun aPhoneWithoutRootHidesKioskAndRootRows() {
        val f = fixture()
        f.deviceMode.frameMode.value = false
        f.root.rootStatus.value = RootStatus.Missing
        show(f)
        row("frame_mode").assertExists()
        compose.onNodeWithText("Not active now: PFrame works like a normal app · Auto turns it on when root is granted").assertExists()
        (kioskRows + "root_status").forEach { row(it).assertDoesNotExist() }
        listOf("cache_size", "open_android_settings", "export_settings", "import_settings", "view_log", "exit").forEach { row(it).assertExists() }
    }

    @Test
    fun frameModeOnWithoutRootShowsKioskRowsAndGrant() {
        val f = fixture(CONFIGURED.copy(system = Settings.System(frameMode = FrameMode.On)))
        f.root.rootStatus.value = RootStatus.Missing
        show(f)
        kioskRows.forEach { row(it).assertExists() }
        row("root_status").assertExists()
        compose.onNodeWithText("Grant").assertExists()
    }

    @Test
    fun frameModeOffWithRootHidesKioskRowsButKeepsTheRootLine() {
        val f = fixture(CONFIGURED.copy(system = Settings.System(frameMode = FrameMode.Off)))
        f.deviceMode.frameMode.value = false
        show(f)
        kioskRows.forEach { row(it).assertDoesNotExist() }
        row("root_status").assertExists()
    }

    @Test
    fun choosingAFrameModeStoresItAtOnce() {
        val f = fixture()
        show(f)
        compose.onNodeWithText("Off").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(FrameMode.Off, f.repo.settings.value.system.frameMode)
        // Frame mode follows the setting through DeviceMode: the kiosk rows go.
        f.deviceMode.frameMode.value = false
        compose.waitForIdle()
        kioskRows.forEach { row(it).assertDoesNotExist() }
    }

    @Test
    @Config(sdk = [29])
    fun noExactTimingRowOnAndroid10() {
        val f = fixture()
        f.deviceMode.exactAlarms.value = false
        show(f, group = SettingsGroup.Schedule)
        row("exact_timing").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [Config.NEWEST_SDK])
    fun exactTimingShowsItsStateAndOpensAndroidsPageAfterTheWatchdog() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val f = fixture()
        val calls = mutableListOf<String>()
        val watchdog = object : AppWatchdog {
            override fun setInForeground(inForeground: Boolean) = Unit
            override fun onUserLeaveHint() = Unit
            override fun exitOnPurpose() {
                // Nothing was started yet when the watchdog hears of it.
                calls += "exitOnPurpose:" + (shadowOf(app).peekNextStartedActivity() == null)
            }
        }
        val vm = SettingsViewModel(
            settingsRepository = f.repo,
            immich = f.immich,
            photoPool = { f.pool },
            imageService = f.images,
            rootShell = f.root,
            homeRole = f.home,
            watchdog = watchdog,
            platform = AndroidSettingsPlatform(app, f.root, f.home),
            applyScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            dispatchers = FakeDispatcherProvider(Dispatchers.Unconfined),
            deviceMode = f.deviceMode,
            documents = f.documents,
        )
        show(f, vm, SettingsGroup.Schedule)
        row("exact_timing").performScrollTo().assertExists()
        compose.onNodeWithText("Allowed").assertExists()
        compose.onNodeWithText("Allow").assertDoesNotExist()

        f.deviceMode.exactAlarms.value = false
        compose.waitForIdle()
        compose.onNodeWithText("Not allowed: active hours and the midnight refresh may run a few minutes late").assertExists()
        compose.onNodeWithText("Allow").performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(listOf("exitOnPurpose:true"), calls)
        val intent: Intent = shadowOf(app).nextStartedActivity
        assertEquals(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, intent.action)
        assertEquals("package:${app.packageName}", intent.dataString)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
