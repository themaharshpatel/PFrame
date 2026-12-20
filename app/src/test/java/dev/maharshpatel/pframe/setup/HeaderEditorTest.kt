package dev.maharshpatel.pframe.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F08 section 2: header add, edit, delete; an invalid name shows its error. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1138dp-h711dp-land")
class HeaderEditorTest {

    @get:Rule
    val compose = createComposeRule()

    private var rows by mutableStateOf(listOf<HeaderRow>())
    private var nextId = 1L

    private fun setEditor() {
        compose.setContent {
            PFrameTheme {
                HeaderEditor(
                    rows = rows,
                    onNameChange = { id, name -> rows = rows.map { if (it.id == id) it.copy(name = name) else it } },
                    onValueChange = { id, value -> rows = rows.map { if (it.id == id) it.copy(value = value) else it } },
                    onDelete = { id -> rows = rows.filterNot { it.id == id } },
                    onAdd = { nextId++.also { rows = rows + HeaderRow(it, "", "") } },
                    onDone = {},
                )
            }
        }
    }

    @Test
    fun addEditDelete() {
        setEditor()
        compose.onNodeWithText("No custom headers.").assertExists()

        compose.onNodeWithTag(SetupTags.ADD_HEADER).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SetupTags.headerName(0)).assertIsFocused()
        compose.onNodeWithText("Name needed").assertExists()

        compose.onNodeWithTag(SetupTags.headerName(0)).performTextInput("X-Gate")
        compose.onNodeWithText("Value needed").assertExists()
        compose.onNodeWithTag(SetupTags.headerValue(0)).performTextInput("gate-value")
        compose.onNodeWithText("Value needed").assertDoesNotExist()
        compose.onNodeWithTag(SetupTags.headerValue(0)).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)) // masked
        assertEquals(listOf("X-Gate" to "gate-value"), rows.map { it.name to it.value })

        compose.onNodeWithTag(SetupTags.ADD_HEADER).performClick()
        compose.onNodeWithTag(SetupTags.headerName(1)).performTextInput("X-Other")
        compose.onNodeWithTag(SetupTags.headerValue(1)).performTextInput("v")
        assertEquals(2, rows.size)

        compose.onNodeWithTag(SetupTags.headerDelete(0)).performClick()
        assertEquals(listOf("X-Other"), rows.map { it.name })
        compose.onNodeWithTag(SetupTags.headerName(1)).assertDoesNotExist()
    }

    @Test
    fun invalidNameShowsError() {
        rows = listOf(HeaderRow(nextId++, "X-Gate", "v"))
        setEditor()
        compose.onNodeWithTag(SetupTags.headerName(0)).performTextReplacement("bad name")
        compose.onNodeWithText("Only letters, digits and - ! # $ % & ' * + . ^ _ ` | ~ are allowed").assertExists()
        compose.onNodeWithTag(SetupTags.headerName(0)).performTextReplacement("Host")
        compose.onNodeWithText("Host is set by PFrame").assertExists()
        compose.onNodeWithTag(SetupTags.headerName(0)).performTextReplacement("X-Fine")
        compose.onNodeWithText("Host is set by PFrame").assertDoesNotExist()
    }
}
