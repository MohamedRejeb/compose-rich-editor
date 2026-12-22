package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.input.ImeAction
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlinx.coroutines.awaitCancellation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * The action key of a soft keyboard, sent the way the platform sends it. A single line field
 * that sets no action shows the Done key, and the platform reports [ImeAction.Done] for it.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SingleLineKeyboardActionTest {

    private fun callbacksFor(
        sent: ImeAction,
        keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
        singleLine: Boolean = true,
    ): List<String> {
        val called = mutableListOf<String>()
        val focusRequester = FocusRequester()
        val state = RichTextState()
        var request: PlatformTextInputMethodRequest? = null
        runDesktopComposeUiTest {
            setContent {
                InterceptPlatformTextInput(
                    interceptor = { newRequest, _ ->
                        request = newRequest
                        awaitCancellation()
                    },
                ) {
                    BasicRichTextEditor(
                        state = state,
                        modifier = Modifier.focusRequester(focusRequester),
                        singleLine = singleLine,
                        keyboardOptions = keyboardOptions,
                        keyboardActions = KeyboardActions(
                            onDone = { called += "done" },
                            onSearch = { called += "search" },
                        ),
                    )
                }
            }
            runOnIdle { focusRequester.requestFocus() }
            waitForIdle()
            runOnIdle { assertNotNull(assertNotNull(request).onImeAction)(sent) }
        }
        return called
    }

    @Test
    fun `onDone runs when no action is set`() =
        assertEquals(listOf("done"), callbacksFor(ImeAction.Done))

    @Test
    fun `onDone runs for the default action`() =
        assertEquals(listOf("done"), callbacksFor(ImeAction.Done, KeyboardOptions(imeAction = ImeAction.Default)))

    @Test
    fun `an explicit action runs its own callback`() =
        assertEquals(listOf("search"), callbacksFor(ImeAction.Search, KeyboardOptions(imeAction = ImeAction.Search)))

    @Test
    fun `a multi line editor without an action runs no callback`() =
        assertEquals(emptyList(), callbacksFor(ImeAction.Done, singleLine = false))
}
