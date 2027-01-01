package top.suzhelan.bili.biz.message.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.suzhelan.bili.api.ApiException
import top.suzhelan.bili.biz.message.api.PrivateMessageApi
import top.suzhelan.bili.biz.message.api.PrivateMessageService
import top.suzhelan.bili.biz.message.api.optionalMessageRequest
import top.suzhelan.bili.biz.message.api.textMessageError
import top.suzhelan.bili.biz.message.api.toMessage
import top.suzhelan.bili.biz.message.entity.MessagePage
import top.suzhelan.bili.biz.message.entity.PrivateMessage
import top.suzhelan.bili.shared.auth.config.LoginMapper
import top.suzhelan.bili.shared.navigation.SharedScreen

data class MessageComposerState(
    val draft: String = "",
    val sending: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val sentCount: Int = 0,
)

class PrivateMessageViewModel(
    conversation: SharedScreen.PrivateMessage,
    accountId: Long,
) : ViewModel() {
    private val controller = PrivateConversationController(
        viewModelScope, conversation, accountId, PrivateMessageApi(),
    ) { LoginMapper.isLogin() && LoginMapper.getMid() == accountId }

    val messages = controller.messages
    val composer = controller.composer
    val localMessages = controller.localMessages
    val canSend = controller.canSend

    fun updateDraft(text: String) = controller.updateDraft(text)
    fun send() = controller.send()
    fun resume() = controller.resume()
    fun pause() = controller.pause()
    fun setLatestVisible(visible: Boolean) = controller.setLatestVisible(visible)
}

/** 会话内的读取、已读确认和发送状态独立于 UI，便于用模拟接口验证。 */
internal class PrivateConversationController(
    private val scope: CoroutineScope,
    private val conversation: SharedScreen.PrivateMessage,
    private val accountId: Long,
    private val service: PrivateMessageService,
    private val isCurrentAccount: () -> Boolean,
) {
    private var active = false
    private var latestVisible = true
    private var latestSequence = 0uL
    private var acknowledged = 0uL
    private var ackJob: Job? = null
    private var pollJob: Job? = null

    private val _composer = MutableStateFlow(MessageComposerState())
    val composer = _composer.asStateFlow()
    private val _localMessages = MutableStateFlow<List<PrivateMessage>>(emptyList())
    val localMessages = _localMessages.asStateFlow()

    val canSend = conversation.talkerId > 0 && conversation.sessionType in 1..2 &&
        (conversation.sessionType != 1 || conversation.talkerId != accountId)

    val messages = MessagePager(scope, PrivateMessage::id) { cursor ->
        check(isCurrentAccount()) { "登录状态已变化" }
        val data = service.history(conversation, cursor["end_seqno"])
        check(isCurrentAccount()) { "登录状态已变化" }
        val records = data.messages.orEmpty()
        if (cursor.isEmpty() && records.isNotEmpty()) {
            data.maxSeqno.content.toULongOrNull()?.let { latestSequence = maxOf(latestSequence, it) }
            acknowledgeLatest()
        }
        MessagePage(
            items = records.filter { it.type != 5 && it.status != 2 }.map { it.toMessage() },
            next = if (data.hasMore != 0 && records.isNotEmpty()) {
                mapOf("end_seqno" to data.minSeqno.content)
            } else null,
        )
    }

    init {
        scope.launch {
            messages.state.collect { page ->
                // 发送回执先在本地展示；服务端同步后按 msg_key 去重，绝不重复显示。
                val ids = page.items.mapTo(mutableSetOf(), PrivateMessage::id)
                _localMessages.update { local -> local.filterNot { it.id in ids } }
            }
        }
    }

    fun updateDraft(text: String) {
        _composer.update { state ->
            if (state.sending) state else state.copy(draft = text, error = null, notice = null)
        }
    }

    fun send() {
        val state = _composer.value
        if (state.sending || !canSend || !isCurrentAccount()) return
        val validationError = textMessageError(state.draft)
        if (validationError != null) {
            _composer.value = state.copy(error = validationError)
            return
        }
        _composer.value = state.copy(sending = true, error = null, notice = null)
        scope.launch {
            try {
                val receipt = service.sendText(conversation, accountId, state.draft)
                ensureActive()
                if (!isCurrentAccount()) {
                    _composer.update { it.copy(sending = false) }
                    return@launch
                }
                val local = PrivateMessage("key:${receipt.key}", accountId, receipt.timestamp, receipt.text)
                if (messages.state.value.items.none { it.id == local.id }) {
                    _localMessages.update { (listOf(local) + it).distinctBy(PrivateMessage::id) }
                }
                _composer.update {
                    it.copy(draft = "", sending = false, notice = receipt.notice.takeIf(String::isNotBlank),
                        sentCount = it.sentCount + 1)
                }
                messages.load()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                ensureActive()
                _composer.update {
                    it.copy(sending = false, error = error.sendError())
                }
                // 网络错误可能在服务器收到消息后发生，不自动重复发送。
                messages.load()
            }
        }
    }

    fun resume() {
        active = true
        messages.load()
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            // 仅在前台且正看最新消息时轻量刷新，不打断翻阅历史。
            while (isActive && isCurrentAccount()) {
                delay(15_000)
                if (active && latestVisible && isCurrentAccount() && messages.state.value.error == null) {
                    messages.load()
                }
            }
        }
    }

    fun pause() {
        active = false
        pollJob?.cancel()
        pollJob = null
    }

    fun setLatestVisible(visible: Boolean) {
        if (latestVisible == visible) return
        latestVisible = visible
        if (visible && active && isCurrentAccount()) {
            acknowledgeLatest()
            messages.load()
        }
    }

    private fun acknowledgeLatest() {
        if (!active || !latestVisible || !isCurrentAccount() || latestSequence <= acknowledged ||
            ackJob?.isActive == true) return
        ackJob = scope.launch {
            // 已读序列号单向递增，避免并发确认旧序列覆盖新序列。
            while (active && latestVisible && isCurrentAccount() && latestSequence > acknowledged) {
                val sequence = latestSequence
                val result = optionalMessageRequest {
                    service.acknowledge(conversation, sequence.toString())
                }
                ensureActive()
                if (result == null) break
                acknowledged = sequence
            }
        }
    }

    private fun Exception.sendError(): String = when (this) {
        is ApiException -> when (code) {
            -101 -> "登录已失效，请重新登录"
            -412, 412, -352, -403, 403, 429 -> "发送暂时受限，请稍后重试"
            in 21000..799999 -> message
            else -> "发送结果暂不确定，请刷新聊天记录确认后再重试"
        }
        is IllegalArgumentException -> message ?: "消息无法发送"
        else -> "发送结果暂不确定，请刷新聊天记录确认后再重试"
    }
}
