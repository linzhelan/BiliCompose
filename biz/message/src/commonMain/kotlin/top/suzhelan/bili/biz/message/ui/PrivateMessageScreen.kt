package top.suzhelan.bili.biz.message.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBackIosNew
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import top.suzhelan.bili.biz.message.api.MAX_MESSAGE_BYTES
import top.suzhelan.bili.biz.message.api.encodeTextMessage
import top.suzhelan.bili.biz.message.entity.PrivateMessage
import top.suzhelan.bili.biz.message.viewmodel.MessageComposerState
import top.suzhelan.bili.biz.message.viewmodel.PrivateMessageViewModel
import top.suzhelan.bili.shared.auth.config.LoginMapper
import top.suzhelan.bili.shared.common.ui.AppScaffold
import top.suzhelan.bili.shared.common.ui.TitleUI
import top.suzhelan.bili.shared.common.util.TimeUtils
import top.suzhelan.bili.shared.navigation.LocalNavigation
import top.suzhelan.bili.shared.navigation.SharedScreen
import top.suzhelan.bili.shared.navigation.currentOrThrow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateMessageScreen(conversation: SharedScreen.PrivateMessage) {
    val navigation = LocalNavigation.currentOrThrow
    val isLoggedIn by LoginMapper.isLoginState
    if (!isLoggedIn) {
        AppScaffold(topBar = { TitleUI(conversation.title, navigation::pop) }) {
            MessageLoginPrompt { navigation.push(SharedScreen.Login) }
        }
        return
    }

    val mid = LoginMapper.getMid()
    val viewModel = viewModel(key = "$mid:${conversation.sessionType}:${conversation.talkerId}") {
        PrivateMessageViewModel(conversation, mid)
    }
    val page by viewModel.messages.state.collectAsStateWithLifecycle()
    val composer by viewModel.composer.collectAsStateWithLifecycle()
    val localMessages by viewModel.localMessages.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var followLatest by remember { mutableStateOf(true) }
    val displayed = (localMessages + page.items).distinctBy(PrivateMessage::id)
    val showTimes = remember(displayed) {
        displayed.mapIndexedNotNull { index, message ->
            val older = displayed.getOrNull(index + 1)
            message.id.takeIf { message.time > 0 && (older == null || message.time - older.time >= 300) }
        }.toSet()
    }

    LifecycleResumeEffect(viewModel) {
        viewModel.resume()
        onPauseOrDispose { viewModel.pause() }
    }
    LaunchedEffect(viewModel, listState) {
        // 用户翻阅历史时保留阅读位置；只有回到最新消息才自动跟随新消息。
        snapshotFlow { listState.isScrollInProgress to (listState.firstVisibleItemIndex == 0) }
            .collect { (scrolling, latest) ->
                if (scrolling) followLatest = latest
                viewModel.setLatestVisible(latest)
            }
    }
    LaunchedEffect(displayed.firstOrNull()?.id) {
        if (followLatest && displayed.isNotEmpty()) listState.requestScrollToItem(0)
    }
    LaunchedEffect(composer.sentCount) {
        if (composer.sentCount > 0 && displayed.isNotEmpty()) {
            followLatest = true
            listState.requestScrollToItem(0)
        }
    }

    AppScaffold(topBar = {
        TopAppBar(
            title = { Text(conversation.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = navigation::pop) {
                    Icon(Icons.Outlined.ArrowBackIosNew, contentDescription = "返回")
                }
            },
            actions = {
                if (conversation.sessionType == 1) {
                    IconButton(onClick = { navigation.push(SharedScreen.UserProfile(conversation.talkerId)) }) {
                        Icon(Icons.Outlined.PersonOutline, contentDescription = "查看用户主页")
                    }
                }
                IconButton(onClick = { viewModel.messages.load() }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新消息")
                }
            },
        )
    }) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                MessageList(
                    pager = viewModel.messages,
                    reverseLayout = true,
                    listState = listState,
                    headItems = localMessages,
                    key = PrivateMessage::id,
                ) { message ->
                    PrivateMessageBubble(
                        message,
                        isMine = message.senderId == mid,
                        showTime = message.id in showTimes,
                    ) { target -> navigation.push(target) }
                }
                if (listState.firstVisibleItemIndex > 0) {
                    Surface(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 4.dp,
                    ) {
                        TextButton(onClick = {
                            followLatest = true
                            scope.launch { listState.animateScrollToItem(0) }
                        }) { Text("回到最新") }
                    }
                }
            }
            if (viewModel.canSend) {
                PrivateMessageComposer(composer, viewModel::updateDraft, viewModel::send)
            }
        }
    }
}

@Composable
private fun PrivateMessageComposer(
    state: MessageComposerState,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tooLong = encodeTextMessage(state.draft).encodeToByteArray().size > MAX_MESSAGE_BYTES
    Surface(color = colors.surface) {
        Column {
            HorizontalDivider()
            if (state.error != null || tooLong) {
                Text(
                    text = if (tooLong) "消息过长（最多 2000 字节）" else state.error.orEmpty(),
                    color = colors.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            state.notice?.let {
                Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.weight(1f),
                    enabled = !state.sending,
                    isError = tooLong,
                    placeholder = { Text("输入消息") },
                    maxLines = 4,
                    minLines = 1,
                    shape = RoundedCornerShape(12.dp),
                )
                Button(
                    onClick = onSend,
                    enabled = !state.sending && state.draft.isNotBlank() && !tooLong,
                ) { Text(if (state.sending) "发送中" else "发送") }
            }
        }
    }
}

@Composable
private fun PrivateMessageBubble(
    message: PrivateMessage,
    isMine: Boolean,
    showTime: Boolean,
    onOpen: (SharedScreen) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val target = message.target
    val click = if (target != null) Modifier.clickable { onOpen(target) } else Modifier
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showTime) {
            Text(
                TimeUtils.formatTime(message.time),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
        Surface(
            modifier = Modifier.widthIn(max = 320.dp).align(if (isMine) Alignment.End else Alignment.Start),
            shape = RoundedCornerShape(12.dp),
            color = if (isMine) colors.primaryContainer else colors.surfaceContainer,
            contentColor = if (isMine) colors.onPrimaryContainer else colors.onSurface,
        ) {
            Column(
                modifier = click.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (message.image.isNotBlank()) {
                    AsyncImage(
                        message.image,
                        contentDescription = message.text,
                        modifier = Modifier.widthIn(max = 220.dp).heightIn(max = 220.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
                if (target == null) {
                    SelectionContainer { Text(message.text, style = MaterialTheme.typography.bodyMedium) }
                } else {
                    Text(message.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
