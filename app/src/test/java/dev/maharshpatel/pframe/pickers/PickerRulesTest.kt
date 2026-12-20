package dev.maharshpatel.pframe.pickers

import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** F10 section 6: filter function and include/exclude conflict rules. */
class PickerRulesTest {

    @Test
    fun filterIsCaseAndAccentInsensitive() {
        assertTrue(PickerSearch.matches("Zoë", "zoe"))
        assertTrue(PickerSearch.matches("zoe", "ZOË"))
        assertTrue(PickerSearch.matches("Zoë's birthday", "BIRTH"))
        assertTrue(PickerSearch.matches("Ålesund trip", "ales"))
        assertTrue(PickerSearch.matches("Crème brûlée", "creme brulee"))
        assertTrue(PickerSearch.matches("Anything", "  "))
        assertFalse(PickerSearch.matches("Zoë", "zoey"))
    }

    @Test
    fun filterKeepsOrder() {
        val names = listOf("Holidays", "Zoë's birthday", "Zoo", "Family")
        assertEquals(listOf("Zoë's birthday", "Zoo"), PickerSearch.filter(names, "zo") { it })
        assertEquals(names, PickerSearch.filter(names, "") { it })
    }

    @Test
    fun includeModeBlocksExcludedItems() {
        val photos = Settings.Photos(useAllPhotos = false, albumIds = setOf("a"), excludedAlbumIds = setOf("x"))
        assertEquals(PickerConflict.AlreadyExcluded, PickerRules.conflictOf(PickerKind.Albums, PickerMode.Include, photos, "x"))
        assertEquals(PickerConflict.None, PickerRules.conflictOf(PickerKind.Albums, PickerMode.Include, photos, "a"))
        assertEquals(PickerConflict.None, PickerRules.conflictOf(PickerKind.Albums, PickerMode.Include, photos, "b"))
    }

    @Test
    fun excludeModeBlocksIncludedItemsWhileAllPhotosIsOff() {
        val off = Settings.Photos(useAllPhotos = false, personIds = setOf("p"), excludedPersonIds = setOf("q"))
        assertEquals(PickerConflict.AlreadyIncluded, PickerRules.conflictOf(PickerKind.People, PickerMode.Exclude, off, "p"))
        assertEquals(PickerConflict.None, PickerRules.conflictOf(PickerKind.People, PickerMode.Exclude, off, "q"))
        // With All photos on, the include list is ignored by the pool and does not block.
        val on = off.copy(useAllPhotos = true)
        assertEquals(PickerConflict.None, PickerRules.conflictOf(PickerKind.People, PickerMode.Exclude, on, "p"))
    }

    @Test
    fun kindsDoNotMix() {
        val photos = Settings.Photos(useAllPhotos = false, albumIds = setOf("id"), excludedPersonIds = setOf("id"))
        assertEquals(PickerConflict.None, PickerRules.conflictOf(PickerKind.People, PickerMode.Exclude, photos, "id"))
        assertEquals(PickerConflict.None, PickerRules.conflictOf(PickerKind.Albums, PickerMode.Include, photos, "id"))
    }

    @Test
    fun toggleNeverSelectsAConflictButAlwaysUnselects() {
        assertEquals(listOf("a", "b"), PickerRules.toggle(listOf("a"), "b", PickerConflict.None))
        assertEquals(listOf("a"), PickerRules.toggle(listOf("a"), "b", PickerConflict.AlreadyExcluded))
        assertEquals(emptyList<String>(), PickerRules.toggle(listOf("a"), "a", PickerConflict.AlreadyIncluded))
    }

    @Test
    fun withSelectionReplacesOnlyItsOwnSet() {
        val photos = Settings.Photos(albumIds = setOf("a"), excludedAlbumIds = setOf("x"), personIds = setOf("p"))
        val included = PickerRules.withSelection(PickerKind.Albums, PickerMode.Include, photos, setOf("b"))
        assertEquals(photos.copy(albumIds = setOf("b")), included)
        val excluded = PickerRules.withSelection(PickerKind.People, PickerMode.Exclude, photos, setOf("q"))
        assertEquals(photos.copy(excludedPersonIds = setOf("q")), excluded)
        assertEquals(setOf("x"), PickerRules.selectedIds(PickerKind.Albums, PickerMode.Exclude, photos))
    }

    @Test
    fun countsAreGroupedWithSpaces() {
        assertEquals("0", formatCount(0))
        assertEquals("999", formatCount(999))
        assertEquals("1\u00A0234", formatCount(1234))
        assertEquals("12\u00A0345", formatCount(12345))
        assertEquals("1\u00A0000\u00A0000", formatCount(1_000_000))
    }
}
