package com.hiosdra.hreader.presentation

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeTestRule
import org.junit.Assert.assertEquals
import org.robolectric.RuntimeEnvironment

internal fun ComposeTestRule.assertControlsAreAccessible() {
    waitForIdle()
    val controls = onAllNodes(hasClickAction() and isNotTextField).fetchSemanticsNodes()
    check(controls.isNotEmpty()) { "No controls to audit" }
    assertEquals(
        "Controls without a spoken name",
        emptyList<String>(),
        controls.filter { it.spokenName().isBlank() }.map(SemanticsNode::toString)
    )
    assertEquals(
        "Controls without a role",
        emptyList<String>(),
        controls.filter { it.hasNoRole() }.map { it.spokenName() } - materialSheetControls
    )
}

private val materialSheetControls: Set<String>
    get() = with(RuntimeEnvironment.getApplication()) {
        setOf(
            getString(androidx.compose.ui.R.string.close_sheet),
            getString(androidx.compose.material3.R.string.m3c_bottom_sheet_drag_handle_description)
        )
    }

private val isNotTextField = SemanticsMatcher("is not a text field") {
    SemanticsActions.SetText !in it.config
}

private fun SemanticsNode.spokenName(): String =
    config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ") +
        config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }

private fun SemanticsNode.hasNoRole(): Boolean = config.getOrNull(SemanticsProperties.Role) == null
