package com.mohamedrejeb.richeditor.sample.common.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.sample.common.components.RichTextStyleButton
import com.mohamedrejeb.richeditor.sample.common.components.SampleEditor
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.sample.common.lab.EDITOR_LAB_ENABLED
import com.mohamedrejeb.richeditor.sample.common.navigation.Route

private class Demo(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val route: String,
)

private class DemoGroup(val title: String, val demos: List<Demo>)

private val groups = listOfNotNull(
    DemoGroup(
        "Editing",
        listOf(
            Demo("Editors", "Basic, Material 3 and read-only", Icons.Outlined.TextFields, Route.RICH_EDITOR),
            Demo("Headings", "Heading levels 1 to 6", Icons.Outlined.Title, Route.HEADINGS),
            Demo("Lists", "Markers, indents and alignment", Icons.AutoMirrored.Outlined.FormatListBulleted, Route.LISTS),
            Demo("Links", "Add, edit and remove links", Icons.Outlined.Link, Route.LINKS),
            Demo("Images", "Inline images loaded with Coil", Icons.Outlined.Image, Route.IMAGES),
            Demo("Undo and redo", "Edit history and shortcuts", Icons.AutoMirrored.Outlined.Undo, Route.UNDO_REDO),
        ),
    ),
    DemoGroup(
        "Rich content",
        listOf(
            Demo("Document viewer", "Tables, quotes, tasks and your own blocks", Icons.AutoMirrored.Outlined.Article, Route.VIEWER),
            Demo("Editor blocks", "Tables, images and a poll inside the editor", Icons.Outlined.Dashboard, Route.EDITOR_BLOCKS),
            Demo("Code blocks", "Syntax highlighting and copy", Icons.Outlined.DataObject, Route.CODE_BLOCKS),
            Demo("Mentions and triggers", "@ mentions, # tags and / commands", Icons.Outlined.AlternateEmail, Route.MENTIONS),
            Demo("Expandable text", "Long text with See more", Icons.Outlined.UnfoldMore, Route.EXPANDABLE),
        ),
    ),
    DemoGroup(
        "Import and export",
        listOf(
            Demo("HTML", "Rich text to HTML and back", Icons.Outlined.Code, Route.HTML),
            Demo("Markdown", "Rich text to Markdown and back", Icons.AutoMirrored.Outlined.Notes, Route.MARKDOWN),
        ),
    ),
    DemoGroup(
        "Examples",
        listOf(
            Demo("AI chat", "Answers that stream in, with stop and retry", Icons.AutoMirrored.Outlined.Chat, Route.AI_CHAT),
            Demo("Slack", "Channel messages and a composer", Icons.Outlined.Tag, Route.SLACK),
            Demo("GitHub", "Issue comments in Markdown", Icons.Outlined.Commit, Route.GITHUB),
            Demo("Notion", "Blocks with a slash menu", Icons.AutoMirrored.Outlined.Article, Route.NOTION),
            Demo("Claude", "A composer with mentions and commands", Icons.Outlined.AutoAwesome, Route.CLAUDE),
        ),
    ),
    DemoGroup(
        "Developer",
        listOf(Demo("Editor lab", "State readout and event log", Icons.Outlined.BugReport, Route.EDITOR_LAB)),
    ).takeIf { EDITOR_LAB_ENABLED },
)

private val CardShape = RoundedCornerShape(16.dp)

@Composable
fun HomeScreen(onOpen: (route: String) -> Unit) {
    SampleScaffold(
        title = "Compose Rich Editor",
        navigateBack = null,
    ) { paddingValues ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = paddingValues.calculateTopPadding() + 4.dp,
                bottom = paddingValues.calculateBottomPadding() + 32.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                ) {
                    Text(
                        text = "A rich text editor for Compose Multiplatform. Try it below, or pick a feature.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TryItCard()
                }
            }

            items(groups) { group ->
                DemoGroupCard(
                    group = group,
                    onOpen = onOpen,
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun TryItCard() {
    val state = rememberRichTextState()

    LaunchedEffect(Unit) {
        state.setHtml("<p>Select some text and make it <b>bold</b>, <i>italic</i> or <u>underlined</u>.</p>")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CardShape),
    ) {
        Row(modifier = Modifier.padding(horizontal = 4.dp)) {
            RichTextStyleButton(
                onClick = { state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)) },
                isSelected = state.currentSpanStyle.fontWeight == FontWeight.Bold,
                icon = Icons.Outlined.FormatBold,
            )
            RichTextStyleButton(
                onClick = { state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic)) },
                isSelected = state.currentSpanStyle.fontStyle == FontStyle.Italic,
                icon = Icons.Outlined.FormatItalic,
            )
            RichTextStyleButton(
                onClick = { state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.Underline)) },
                isSelected = state.currentSpanStyle.textDecoration?.contains(TextDecoration.Underline) == true,
                icon = Icons.Outlined.FormatUnderlined,
            )
            RichTextStyleButton(
                onClick = { state.toggleUnorderedList() },
                isSelected = state.isUnorderedList,
                icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
            )
            RichTextStyleButton(
                onClick = { state.toggleOrderedList() },
                isSelected = state.isOrderedList,
                icon = Icons.Outlined.FormatListNumbered,
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        SampleEditor(
            state = state,
            modifier = Modifier
                .heightIn(min = 96.dp)
                .padding(16.dp),
        )
    }
}

@Composable
private fun DemoGroupCard(
    group: DemoGroup,
    onOpen: (route: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = group.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 28.dp, bottom = 8.dp),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CardShape),
        ) {
            group.demos.forEachIndexed { index, demo ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(start = 54.dp),
                    )
                }
                DemoRow(demo = demo, onClick = { onOpen(demo.route) })
            }
        }
    }
}

@Composable
private fun DemoRow(demo: Demo, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Icon(
            imageVector = demo.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = demo.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = demo.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
        )
    }
}
