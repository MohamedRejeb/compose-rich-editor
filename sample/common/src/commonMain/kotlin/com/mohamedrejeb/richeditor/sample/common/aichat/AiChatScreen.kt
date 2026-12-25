package com.mohamedrejeb.richeditor.sample.common.aichat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditorDefaults
import kotlinx.coroutines.flow.first

private val MaxWidth = 720.dp
private val ListPadding = 16.dp

@Composable
fun AiChatScreen(
    navigateBack: () -> Unit,
    viewModel: AiChatViewModel = viewModel { AiChatViewModel() },
) {
    SampleScaffold(
        title = "AI chat",
        navigateBack = navigateBack,
    ) { paddingValues ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .windowInsetsPadding(WindowInsets.ime),
        ) {
            val editedTurn = viewModel.editedTurn
            if (editedTurn != null) {
                AnswerEditor(
                    answer = editedTurn.answer.document,
                    model = viewModel.model,
                    onDone = viewModel::finishEditing,
                    onCancel = { viewModel.finishEditing(null) },
                    modifier = Modifier.weight(1f).widthIn(max = MaxWidth).fillMaxWidth().padding(horizontal = 12.dp),
                )
                return@Column
            }
            if (viewModel.turns.isEmpty()) {
                Suggestions(
                    onPick = viewModel::send,
                    modifier = Modifier.weight(1f).widthIn(max = MaxWidth).fillMaxWidth(),
                )
            } else {
                Conversation(
                    turns = viewModel.turns,
                    onRetry = viewModel::retry,
                    onEdit = viewModel::edit,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
            Composer(
                isAnswering = viewModel.isAnswering,
                onSend = viewModel::send,
                onStop = viewModel::stop,
                modifier = Modifier.widthIn(max = MaxWidth).fillMaxWidth().padding(12.dp),
            )
        }
    }
}

@Composable
private fun Conversation(
    turns: List<ChatTurn>,
    onRetry: () -> Unit,
    onEdit: (ChatTurn) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // Saved, so that the list stays where the user left it when the screen comes back.
    var scrolledTurns by rememberSaveable { mutableIntStateOf(0) }

    // A new question goes to the top and its answer grows below it, so the text does not move while it is read.
    LaunchedEffect(turns.size) {
        if (scrolledTurns == turns.size) return@LaunchedEffect
        scrolledTurns = turns.size
        if (turns.isEmpty()) return@LaunchedEffect
        // The list may not have measured the new item yet, and then there is nothing to scroll to.
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it == turns.size }
        listState.animateScrollToItem(turns.lastIndex)
    }

    BoxWithConstraints(modifier) {
        val viewportHeight = maxHeight - ListPadding * 2
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(ListPadding),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(turns, key = { _, turn -> turn.id }) { index, turn ->
                val isLast = index == turns.lastIndex
                ChatTurnItem(
                    turn = turn,
                    onRetry = if (isLast) onRetry else null,
                    onEdit = { onEdit(turn) },
                    modifier = Modifier
                        .widthIn(max = MaxWidth)
                        .fillMaxWidth()
                        // Leaves room below a short answer, so that its question can reach the top.
                        .heightIn(min = if (isLast) viewportHeight else 0.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(horizontal = 20.dp),
    ) {
        Text(
            text = "Ask something",
            style = MaterialTheme.typography.headlineSmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            chatSuggestions.forEach { suggestion ->
                SuggestionChip(onClick = { onPick(suggestion) }, label = { Text(suggestion) })
            }
        }
    }
}

@OptIn(ExperimentalRichTextApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun Composer(
    isAnswering: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prompt = rememberRichTextState()
    // Without derivedStateOf, every typed character would compose the composer again.
    val canSend by remember(prompt) { derivedStateOf { prompt.annotatedString.text.isNotBlank() } }

    LaunchedEffect(prompt) {
        // Typing `**bold**` or `code` between backticks formats it.
        prompt.config.inlineTypingShortcutsEnabled = true
    }

    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(4.dp),
    ) {
        RichTextEditor(
            state = prompt,
            placeholder = { Text("Ask anything") },
            colors = RichTextEditorDefaults.richTextEditorColors(
                containerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.weight(1f).heightIn(max = 160.dp),
        )
        val buttonModifier = Modifier.padding(4.dp)
        if (isAnswering) {
            FilledIconButton(onClick = onStop, modifier = buttonModifier) {
                Icon(Icons.Filled.Stop, contentDescription = "Stop")
            }
        } else {
            FilledIconButton(
                enabled = canSend,
                onClick = {
                    onSend(prompt.toMarkdown())
                    prompt.clear()
                },
                modifier = buttonModifier,
            ) {
                Icon(Icons.Filled.ArrowUpward, contentDescription = "Send")
            }
        }
    }
}
