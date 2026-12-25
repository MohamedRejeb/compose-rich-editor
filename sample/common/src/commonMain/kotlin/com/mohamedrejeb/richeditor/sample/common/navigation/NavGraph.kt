package com.mohamedrejeb.richeditor.sample.common.navigation

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mohamedrejeb.richeditor.sample.common.aichat.AiChatScreen
import com.mohamedrejeb.richeditor.sample.common.claude.ClaudeDemoScreen
import com.mohamedrejeb.richeditor.sample.common.codeblocks.CodeBlocksSampleScreen
import com.mohamedrejeb.richeditor.sample.common.editorblocks.EditorBlocksSampleScreen
import com.mohamedrejeb.richeditor.sample.common.expandable.ExpandableTextSampleScreen
import com.mohamedrejeb.richeditor.sample.common.github.GitHubDemoScreen
import com.mohamedrejeb.richeditor.sample.common.headings.HeadingsSampleScreen
import com.mohamedrejeb.richeditor.sample.common.home.HomeScreen
import com.mohamedrejeb.richeditor.sample.common.htmleditor.HtmlEditorContent
import com.mohamedrejeb.richeditor.sample.common.images.ImagesSampleScreen
import com.mohamedrejeb.richeditor.sample.common.lab.EditorLabScreen
import com.mohamedrejeb.richeditor.sample.common.links.LinksSampleScreen
import com.mohamedrejeb.richeditor.sample.common.listsconfig.ListsConfigSampleScreen
import com.mohamedrejeb.richeditor.sample.common.markdowneditor.MarkdownEditorContent
import com.mohamedrejeb.richeditor.sample.common.mentions.MentionsSampleScreen
import com.mohamedrejeb.richeditor.sample.common.notion.NotionDemoScreen
import com.mohamedrejeb.richeditor.sample.common.richeditor.RichEditorScreen
import com.mohamedrejeb.richeditor.sample.common.slack.SlackDemoScreen
import com.mohamedrejeb.richeditor.sample.common.undoredo.UndoRedoSampleScreen
import com.mohamedrejeb.richeditor.sample.common.viewer.ViewerSampleScreen

internal object Route {
    const val HOME = "home"
    const val RICH_EDITOR = "richEditor"
    const val HTML = "htmlEditor"
    const val MARKDOWN = "markdownEditor"
    const val SLACK = "slack"
    const val MENTIONS = "mentions"
    const val UNDO_REDO = "undoRedo"
    const val LISTS = "listsConfig"
    const val LINKS = "links"
    const val IMAGES = "images"
    const val GITHUB = "github"
    const val NOTION = "notion"
    const val HEADINGS = "headings"
    const val CLAUDE = "claude"
    const val AI_CHAT = "aiChat"
    const val EXPANDABLE = "expandable"
    const val EDITOR_LAB = "editorLab"
    const val CODE_BLOCKS = "codeBlocks"
    const val VIEWER = "viewer"
    const val EDITOR_BLOCKS = "editorBlocks"
}

@Composable
fun NavGraph() {
    val navController = rememberNavController()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    NavHost(
        navController = navController,
        startDestination = Route.HOME,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(keyboardController) {
                detectTapGestures {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                }
            }
    ) {
        composable(Route.HOME) {
            HomeScreen(onOpen = { route -> navController.navigate(route) })
        }

        composable(Route.RICH_EDITOR) {
            RichEditorScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.HTML) {
            HtmlEditorContent(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.MARKDOWN) {
            MarkdownEditorContent(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.SLACK) {
            SlackDemoScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.MENTIONS) {
            MentionsSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.UNDO_REDO) {
            UndoRedoSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.LISTS) {
            ListsConfigSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.AI_CHAT) {
            AiChatScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.CLAUDE) {
            ClaudeDemoScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.GITHUB) {
            GitHubDemoScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.NOTION) {
            NotionDemoScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.LINKS) {
            LinksSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.IMAGES) {
            ImagesSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.HEADINGS) {
            HeadingsSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.EXPANDABLE) {
            ExpandableTextSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.EDITOR_LAB) {
            EditorLabScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.VIEWER) {
            ViewerSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.EDITOR_BLOCKS) {
            EditorBlocksSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }

        composable(Route.CODE_BLOCKS) {
            CodeBlocksSampleScreen(
                navigateBack = { navController.popBackStack() }
            )
        }
    }
}
