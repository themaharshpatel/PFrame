package dev.maharshpatel.pframe.pickers

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeNavigator
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F10 section 6: select two albums, chips appear, remove one by its chip, Done returns one id. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1138dp-h711dp-land")
class AlbumPickerTest {

    @get:Rule
    val compose = createComposeRule()

    /** Coil loader that never touches the network: every request fails at once (grey box). */
    private val imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
        .components {
            add(Interceptor { chain -> ErrorResult(null, chain.request, IllegalStateException("offline test")) })
        }
        .build()

    @Test
    fun selectTwoRemoveOneByChipDoneReturnsOneId() {
        val navigator = FakeNavigator()
        val draft = Settings.Photos(useAllPhotos = false)
        val viewModel = PickerViewModel(PickerKind.Albums, PickerMode.Include, draft, FakeImmichRepository())
        compose.setContent {
            PFrameTheme {
                AlbumPicker(viewModel, imageLoader, onDone = navigator::backWithPhotos, onBack = navigator::back)
            }
        }

        compose.onNodeWithTag(PickerTags.row("album-1")).performClick()
        compose.onNodeWithTag(PickerTags.row("album-2")).performClick()
        compose.onNodeWithTag(PickerTags.row("album-1")).assertIsOn()
        compose.onNodeWithTag(PickerTags.chip("album-1")).assertExists()
        compose.onNodeWithTag(PickerTags.chip("album-2")).assertExists()

        compose.onNodeWithTag(PickerTags.chipRemove("album-1")).performClick()
        compose.onNodeWithTag(PickerTags.chip("album-1")).assertDoesNotExist()
        compose.onNodeWithTag(PickerTags.row("album-1")).assertIsOff()
        compose.onAllNodesWithTag(PickerTags.chip("album-2")).assertCountEquals(1)

        compose.onNodeWithTag(PickerTags.DONE).performClick()
        assertEquals(listOf("backWithPhotos"), navigator.calls)
        assertEquals(draft.copy(albumIds = setOf("album-2")), navigator.lastResult)
    }

    @Test
    fun excludedAlbumIsDisabledInIncludeMode() {
        val draft = Settings.Photos(useAllPhotos = false, excludedAlbumIds = setOf("album-3"))
        val viewModel = PickerViewModel(PickerKind.Albums, PickerMode.Include, draft, FakeImmichRepository())
        compose.setContent {
            PFrameTheme { AlbumPicker(viewModel, imageLoader, onDone = {}, onBack = {}) }
        }
        compose.onNodeWithTag(PickerTags.row("album-3")).performClick()
        compose.onNodeWithTag(PickerTags.row("album-3")).assertIsOff()
        compose.onNodeWithTag(PickerTags.chip("album-3")).assertDoesNotExist()
    }
}
