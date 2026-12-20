package dev.maharshpatel.pframe.setup

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.maharshpatel.pframe.core.contracts.fakes.FakePhotoPool
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.store.FakeSettingsDocuments
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.core.ui.PHONE_QUALIFIERS
import dev.maharshpatel.pframe.pickers.MatchCountState
import dev.maharshpatel.pframe.pickers.ScreenChecks.assertSegmentLabelsFit
import dev.maharshpatel.pframe.pickers.ScreenChecks.assertUsable
import dev.maharshpatel.pframe.pickers.SourcesPanel
import dev.maharshpatel.pframe.weather.LocationContent
import dev.maharshpatel.pframe.weather.LocationUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Setup on a phone held upright (phones and tablets, 2026-12-20): each step's key controls
 * are shown, inside the width and tappable; the header editor stacks its fields; the
 * Memories choice is not cut.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupPhoneTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(): SetupViewModel {
        val settings = FakeSettingsRepository()
        val vm = SetupViewModel(
            settings,
            RecordingImmich(),
            { FakePhotoPool() },
            InMemorySetupDraftStore(),
            SavedStateHandle(),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            { File("missing.json") },
            FakeSettingsDocuments(settings, usePicker = true),
        )
        compose.setContent {
            PFrameTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                SetupContent(
                    state = state,
                    viewModel = vm,
                    usePicker = true,
                    photosPanel = { SourcesPanel(state.photos, vm::onPhotosChange, { _, _ -> }, MatchCountState(count = 12), {}) },
                    locationPicker = { m -> LocationContent(LocationUiState(), {}, {}, {}, {}, {}, {}, m.fillMaxSize()) },
                )
            }
        }
        compose.waitForIdle()
        return vm
    }

    @Test
    fun everyStepFitsAPhone() {
        val vm = show()
        val w = compose.onRoot().fetchSemanticsNode().size.width

        // Welcome.
        compose.onNodeWithTag(SetupTags.IMPORT).assertUsable(w)
        compose.onNodeWithTag(SetupTags.NEXT).assertUsable(w).performClick()

        // Server.
        compose.onNodeWithTag(SetupTags.URL).assertIsDisplayed().performTextInput("immich.test")
        compose.onNodeWithTag(SetupTags.BACK).assertUsable(w)
        compose.onNodeWithTag(SetupTags.NEXT).assertUsable(w).performClick()

        // Headers: name, value and delete all inside the width.
        compose.onNodeWithTag(SetupTags.ADD_HEADER).assertUsable(w).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SetupTags.headerName(0)).assertUsable(w)
        compose.onNodeWithTag(SetupTags.headerValue(0)).assertUsable(w)
        compose.onNodeWithTag(SetupTags.headerDelete(0)).assertUsable(w).performClick()
        compose.onNodeWithTag(SetupTags.NEXT).performClick()

        // Key.
        assertEquals(SetupStep.Key, vm.state.value.step)
        compose.onNodeWithTag(SetupTags.API_KEY).assertUsable(w).performTextInput("test-key")
        compose.waitForIdle()
        compose.onNodeWithTag(SetupTags.TEST).assertUsable(w).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SetupTags.NEXT).assertUsable(w).performClick()

        // Photos: the sources panel and its Memories choice.
        assertEquals(SetupStep.Photos, vm.state.value.step)
        compose.runOnIdle { vm.onPhotosChange(Settings.Photos()) }
        assertTrue(assertSegmentLabelsFit(compose, "setup photos") >= 1)
        compose.onNodeWithTag(SetupTags.NEXT).assertUsable(w).performClick()

        // Location: the search field fits.
        assertEquals(SetupStep.Location, vm.state.value.step)
        compose.onNodeWithTag("weather:search").assertUsable(w)
        compose.onNodeWithTag(SetupTags.NEXT).assertUsable(w)
    }

    @Test
    fun importOnAndroid11AsksForTheFilePicker() {
        val vm = show()
        compose.onNodeWithTag(SetupTags.IMPORT).performClick()
        compose.waitForIdle()
        assertTrue(vm.state.value.pickDocument)
    }
}
