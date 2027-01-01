package top.suzhelan.bili.biz.message.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import top.suzhelan.bili.biz.message.viewmodel.MessageLoad
import top.suzhelan.bili.biz.message.viewmodel.MessagePager
import top.suzhelan.bili.shared.common.ui.LoadingIndicator
import top.suzhelan.bili.shared.common.ui.theme.TipColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> MessageList(
    pager: MessagePager<T>,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    headItems: List<T> = emptyList(),
    key: (T) -> String,
    row: @Composable (T) -> Unit,
) {
    val state by pager.state.collectAsStateWithLifecycle()
    val knownIds = state.items.mapTo(mutableSetOf(), key)
    val displayed = headItems.filterNot { key(it) in knownIds } + state.items
    // 两种布局均按列表索引识别末尾；反向聊天列表的末尾即更早的消息。
    LaunchedEffect(pager, state.next, state.loading, state.error, displayed.size) {
        if (displayed.isNotEmpty() && state.next != null && state.loading == null && state.error == null) {
            snapshotFlow {
                listState.layoutInfo.visibleItemsInfo.any { it.index >= (displayed.size - 2).coerceAtLeast(0) }
            }.first { it }
            pager.load(MessageLoad.More)
        }
    }

    val content: @Composable () -> Unit = {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            reverseLayout = reverseLayout,
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            items(displayed, key = key) { row(it) }
            if (displayed.isNotEmpty() || state.next != null) {
                item {
                    val error = state.error
                    when {
                        error != null -> MessageError(error, pager::retry)
                        state.loading == MessageLoad.More -> Box(
                            Modifier.fillMaxWidth().padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }

                        state.next != null -> Box(
                            Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            TextButton(
                                enabled = state.loading == null,
                                onClick = { pager.load(MessageLoad.More) },
                            ) {
                                Text(if (reverseLayout) "查看更早的消息" else "加载更多")
                            }
                        }

                        else -> Text(
                            text = "没有更多消息了",
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            color = TipColor,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        if (displayed.isEmpty() && state.next == null && state.loading != MessageLoad.PullToRefresh) {
            val error = state.error
            when {
                error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    MessageError(error, pager::retry)
                }

                !state.hasLoaded -> LoadingIndicator()
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无消息", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (reverseLayout) {
        // 上拉即加载旧消息，不使用方向冲突的下拉刷新。
        Box(modifier.fillMaxSize()) { content() }
    } else {
        PullToRefreshBox(
            modifier = modifier.fillMaxSize(),
            isRefreshing = state.loading == MessageLoad.PullToRefresh,
            onRefresh = { pager.load(MessageLoad.PullToRefresh) },
        ) { content() }
    }
}

@Composable
fun MessageLoginPrompt(onLogin: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("登录后查看消息", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onLogin) { Text("登录") }
        }
    }
}

@Composable
private fun MessageError(message: String, retry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = retry) { Text("重试") }
    }
}
