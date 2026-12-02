package top.suzhelan.bili.biz.message.viewmodel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import top.suzhelan.bili.api.ApiException
import top.suzhelan.bili.biz.message.entity.MessagePage

enum class MessageLoad { Refresh, PullToRefresh, More }

data class MessageListState<T>(
    val items: List<T> = emptyList(),
    val hasLoaded: Boolean = false,
    val next: Map<String, String>? = null,
    val loading: MessageLoad? = null,
    val failed: MessageLoad? = null,
    val error: String? = null,
)

class MessagePager<T>(
    private val scope: CoroutineScope,
    private val key: (T) -> String,
    private val fetch: suspend (Map<String, String>) -> MessagePage<T>,
) {
    private val _state = MutableStateFlow(MessageListState<T>())
    val state = _state.asStateFlow()
    private var request: Job? = null

    fun load(mode: MessageLoad = MessageLoad.Refresh) {
        val previous = _state.value
        if (previous.loading != null) {
            if (mode != MessageLoad.PullToRefresh || previous.loading == mode) return
            request?.cancel()
        }
        val cursor = if (mode == MessageLoad.More) previous.next ?: return else emptyMap()
        _state.value = previous.copy(loading = mode, failed = null, error = null)
        request = scope.launch {
            try {
                val page = fetch(cursor)
                ensureActive()
                val next = page.next?.takeUnless { it == cursor }
                // 从子页面返回时，保留已加载、且仍与新首屏衔接的旧记录。
                val anchor = if (mode == MessageLoad.Refresh && next != null) {
                    page.items.lastOrNull()?.let { last ->
                        previous.items.indexOfFirst { key(it) == key(last) }
                    } ?: -1
                } else -1
                val older = if (anchor >= 0) previous.items.drop(anchor + 1) else emptyList()
                val items =
                    if (mode == MessageLoad.More) previous.items + page.items else page.items + older
                _state.value = MessageListState(
                    items = items.distinctBy(key),
                    hasLoaded = true,
                    next = if (older.isNotEmpty()) previous.next else next,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                ensureActive()
                _state.value =
                    previous.copy(loading = null, failed = mode, error = error.messageText())
            }
        }
    }

    fun retry() {
        load(if (_state.value.failed == MessageLoad.More) MessageLoad.More else MessageLoad.Refresh)
    }

    fun clear() {
        request?.cancel()
        _state.value = MessageListState()
    }

    private fun Exception.messageText(): String = when (this) {
        is SerializationException -> "消息数据格式异常，请重试"
        is ApiException -> when (code) {
            -101 -> "登录已失效，请重新登录"
            -412, 412, -352, -403 -> "消息请求暂时受限，请稍后重试"
            else -> message
        }

        else -> "消息加载失败，请重试"
    }
}
