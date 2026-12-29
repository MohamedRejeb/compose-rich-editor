package com.mohamedrejeb.richeditor.sample.common.aichat

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextStreamState
import com.mohamedrejeb.richeditor.sample.common.components.CopyButton
import com.mohamedrejeb.richeditor.ui.RichTextViewerScope
import com.mohamedrejeb.richeditor.ui.material3.RichTextViewer

@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun ChatTurnItem(
    turn: ChatTurn,
    onRetry: (() -> Unit)?,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = modifier) {
        Prompt(turn.prompt, Modifier.align(Alignment.End))
        Answer(turn.answer)

        // Without derivedStateOf, every piece of the answer would compose this item again.
        val isWaiting by remember(turn) { derivedStateOf { turn.isAnswering && turn.answer.markdown.isEmpty() } }
        when {
            isWaiting -> WaitingDot()
            !turn.isAnswering -> AnswerActions(turn, onRetry, onEdit)
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun Prompt(markdown: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .widthIn(max = 480.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        RichTextViewer(markdown = markdown)
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun Answer(state: RichTextStreamState) {
    val uriHandler = LocalUriHandler.current

    SelectionContainer {
        RichTextViewer(state = state, modifier = Modifier.fillMaxWidth()) {
            answerBlocks(openSource = uriHandler::openUri)
        }
    }
}

/** What this app draws itself in an answer. Everything else is the library's. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextViewerScope.answerBlocks(openSource: (url: String) -> Unit) {
    codeBlock("flow") { block ->
        // Half a diagram makes no sense, so its source is shown until it is whole.
        if (block.isComplete) FlowDiagram(steps = block.code.split("->").map { it.trim() }) else DefaultContent()
    }
    math { formula ->
        Formula(formula.latex, MaterialTheme.typography.titleLarge, Modifier.fillMaxWidth())
    }
    inlineMath { formula ->
        Formula(formula.latex, formula.textStyle)
    }
    link(matches = { it.url.startsWith("cite:") }) { link ->
        val source = chatSources[link.url.removePrefix("cite:")]
        Citation(number = link.text, onClick = source?.let { { openSource(it) } })
    }
}

@Composable
private fun Citation(number: String, onClick: (() -> Unit)?) {
    Text(
        text = number,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp),
    )
}

/** Stands in for a LaTeX renderer, which an app brings itself. It only knows what the demo's answers use. */
@Composable
private fun Formula(latex: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(
        text = latex.trim().replace("\\log", "log"),
        style = style.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic),
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowDiagram(steps: List<String>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        steps.forEachIndexed { index, step ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = step,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                if (index < steps.lastIndex) Text("→")
            }
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun AnswerActions(turn: ChatTurn, onRetry: (() -> Unit)?, onEdit: () -> Unit) {
    Column {
        if (turn.hasFailed) {
            Text(
                text = "The connection was lost.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The text as it was received, with the formulas and links that can't be selected.
            if (turn.answer.markdown.isNotEmpty()) {
                CopyButton(content = turn.answer.markdown)
                TextButton(onClick = onEdit) { Text("Edit") }
            }
            if (onRetry != null) TextButton(onClick = onRetry) { Text("Retry") }
        }
    }
}

@Composable
private fun WaitingDot() {
    val transition = rememberInfiniteTransition(label = "waiting")
    val alpha by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 600), RepeatMode.Reverse),
        label = "waiting-alpha",
    )
    Box(
        modifier = Modifier
            .size(10.dp)
            .graphicsLayer { this.alpha = alpha }
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .semantics { contentDescription = "Waiting for the answer" },
    )
}
