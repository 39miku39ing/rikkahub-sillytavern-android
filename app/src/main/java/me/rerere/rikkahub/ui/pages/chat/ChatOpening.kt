package me.rerere.rikkahub.ui.pages.chat

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.repository.RecentChatPreview
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.theme.LocalChatBackground
import me.rerere.rikkahub.ui.theme.readableText

internal sealed interface ChatOpening {
    // No writable chat surface (including its effects) until the complete session is published.
    val partialLoaded: Boolean get() = this is Loading && lines.isNotEmpty()
    val canWrite: Boolean get() = !partialLoaded && this === Ready
    data class Loading(val lines: List<RecentChatPreview.Line> = emptyList()) : ChatOpening
    data object Ready : ChatOpening
    data object Failed : ChatOpening
}

private val placeholders = List(6) { RecentChatPreview.Line(it % 2 == 0, null) }

@Composable
internal fun ChatOpeningContent(opening: ChatOpening, retry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background = LocalChatBackground.current ?: colors.background.copy(alpha = 1f)
    val page = Modifier.fillMaxSize().background(background).safeDrawingPadding().padding(16.dp)
    if (opening === ChatOpening.Failed) {
        val navigator = LocalNavController.current
        val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        Column(
            page.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.chat_page_open_failed), color = colors.onBackground.readableText(background))
            Button(onClick = retry) { Text(stringResource(R.string.chat_page_notice_retry)) }
            FilledTonalButton(onClick = { navigator.navigate(Screen.History) { launchSingleTop = true } }) {
                Text(stringResource(R.string.chat_page_history))
            }
            TextButton(onClick = { dispatcher?.onBackPressed() ?: navigator.popBackStack() }) {
                Text(stringResource(R.string.back), color = colors.primary.readableText(background))
            }
        }
        return
    }
    if (opening !is ChatOpening.Loading) return
    Column(
        page,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(
            modifier = Modifier.weight(1f).padding(bottom = 64.dp),
            reverseLayout = true,
            userScrollEnabled = false,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        ) {
            items(opening.lines.ifEmpty { placeholders }.asReversed()) { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                    val container = if (line.fromUser) colors.secondaryContainer else colors.surfaceContainerHigh
                    val content = if (line.fromUser) colors.onSecondaryContainer else colors.onSurface
                    Surface(
                        modifier = Modifier.widthIn(max = 340.dp),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = container,
                        contentColor = content.readableText(container),
                    ) {
                        if (line.text == null) {
                            Box(Modifier.fillMaxWidth(if (line.fromUser) 0.48f else 0.8f).height(48.dp))
                        } else {
                            Text(line.text, Modifier.padding(16.dp), maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
