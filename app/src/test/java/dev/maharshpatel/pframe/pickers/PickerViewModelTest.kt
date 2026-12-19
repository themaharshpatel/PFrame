package dev.maharshpatel.pframe.pickers

import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** F10 sections 2, 3 and 5: loading, sorting, search, selection and conflicts. */
@OptIn(ExperimentalCoroutinesApi::class)
class PickerViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val immich = FakeImmichRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun albumsAreSortedAndFilteredWithConflicts() = runTest(dispatcher) {
        val draft = Settings.Photos(useAllPhotos = false, albumIds = setOf("album-2"), excludedAlbumIds = setOf("album-3"))
        val vm = PickerViewModel(PickerKind.Albums, PickerMode.Include, draft, immich)
        assertTrue(vm.state.value.loading)
        runCurrent()
        val state = vm.state.value
        assertFalse(state.loading)
        assertEquals(listOf("Family", "Garden", "Holidays", "Zoë's birthday"), state.rows.map { it.item.name })
        assertEquals(listOf(PickerChip("album-2", "Family")), state.chips)
        assertEquals(PickerConflict.AlreadyExcluded, state.rows.single { it.item.id == "album-3" }.conflict)
        assertNull(state.rows.single { it.item.id == "album-3" }.item.imageUrl)
        assertEquals(immich.thumbnailUrl("asset-00"), state.rows.single { it.item.id == "album-1" }.item.imageUrl)

        vm.onToggle("album-3")
        assertEquals(1, vm.state.value.chips.size)

        vm.onQueryChange("ZOE")
        assertEquals(listOf("album-4"), vm.state.value.rows.map { it.item.id })
        vm.onToggle("album-4")
        assertEquals(setOf("album-2", "album-4"), vm.result().albumIds)
        assertEquals(draft.excludedAlbumIds, vm.result().excludedAlbumIds)
    }

    @Test
    fun peopleExcludeModeKeepsMissingIdsAsChips() = runTest(dispatcher) {
        val draft = Settings.Photos(useAllPhotos = false, personIds = setOf("person-1"), excludedPersonIds = setOf("gone"))
        val vm = PickerViewModel(PickerKind.People, PickerMode.Exclude, draft, immich)
        runCurrent()
        val state = vm.state.value
        assertEquals(listOf(PickerChip("gone", null)), state.chips)
        assertEquals(PickerConflict.AlreadyIncluded, state.rows.single { it.item.id == "person-1" }.conflict)
        assertEquals(immich.personFaceUrl("person-2"), state.rows.single { it.item.id == "person-2" }.item.imageUrl)
        vm.onRemove("gone")
        vm.onToggle("person-3")
        assertEquals(setOf("person-3"), vm.result().excludedPersonIds)
        assertEquals(setOf("person-1"), vm.result().personIds)
    }

    @Test
    fun failureThenRetry() = runTest(dispatcher) {
        immich.failWith = Failure.InvalidApiKey
        val vm = PickerViewModel(PickerKind.Albums, PickerMode.Include, Settings.Photos(), immich)
        runCurrent()
        assertEquals(Failure.InvalidApiKey, vm.state.value.failure)
        assertFalse(vm.state.value.loading)

        immich.failWith = null
        vm.onRetry()
        assertTrue(vm.state.value.loading)
        runCurrent()
        assertNull(vm.state.value.failure)
        assertEquals(4, vm.state.value.rows.size)
    }
}
