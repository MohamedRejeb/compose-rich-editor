package com.mohamedrejeb.richeditor.clipboard

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClipboardEventOwnerTest {

    private fun owns(
        editorFocused: Boolean = true,
        ownField: Boolean = false,
        anyField: Boolean = ownField,
        shortcut: Boolean = false,
        sawKey: Boolean = false,
    ) = ownsClipboardEvent(
        isEditorFocused = editorFocused,
        isOwnFieldFocused = ownField,
        isAnyFieldFocused = anyField,
        isShortcut = shortcut,
        sawShortcutKey = sawKey,
    )

    @Test
    fun theKeyComesAfterTheEventInAnEditorThatTakesInput() =
        assertTrue(owns(ownField = true, shortcut = true, sawKey = false))

    @Test
    fun theMenuOfTheBrowserOnTheEditor() {
        assertTrue(owns(ownField = true))
        assertTrue(owns())
    }

    @Test
    fun aReadOnlyEditorGoesByTheKey() {
        // Compose focuses a field of its own for the event.
        assertTrue(owns(anyField = true, shortcut = true, sawKey = true))
        assertTrue(owns(shortcut = true, sawKey = true))
    }

    @Test
    fun aFieldInADialogKeepsItsEvents() {
        assertFalse(owns(anyField = true, shortcut = true))
        assertFalse(owns(anyField = true))
        assertFalse(owns(shortcut = true))
    }

    @Test
    fun anEditorWithoutFocusOwnsNothing() {
        assertFalse(owns(editorFocused = false, ownField = true))
        assertFalse(owns(editorFocused = false, shortcut = true, sawKey = true))
    }
}
