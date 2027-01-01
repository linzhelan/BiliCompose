package top.suzhelan.bili.biz.message.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.suzhelan.bili.biz.message.api.AppMessageApi
import top.suzhelan.bili.biz.message.api.MessageApi
import top.suzhelan.bili.biz.message.api.optionalMessageRequest
import top.suzhelan.bili.biz.message.entity.InboxMessage
import top.suzhelan.bili.biz.message.entity.MessageTab
import top.suzhelan.bili.shared.auth.config.LoginMapper

class MessageViewModel : ViewModel() {
    private val api = MessageApi()
    private var accountId: Long? = null
    private var notificationJob: Job? = null
    private var privateUnreadJob: Job? = null
    private val _unread = MutableStateFlow<Map<MessageTab, Int>>(emptyMap())
    val unread = _unread.asStateFlow()

    val pages = MessageTab.entries.associateWith { tab ->
        MessagePager(viewModelScope, InboxMessage::id) { cursor ->
            api.inbox(tab, cursor).also {
                if (cursor.isEmpty()) {
                    if (tab == MessageTab.Private) refreshPrivateUnread() else refreshNotificationUnread()
                }
            }
        }
    }

    fun onResume() {
        if (!updateAccount()) return
        refreshNotificationUnread()
        refreshPrivateUnread()
    }

    private fun refreshPrivateUnread() {
        if (privateUnreadJob?.isActive == true) return
        privateUnreadJob = viewModelScope.launch {
            val current = accountId
            val result = optionalMessageRequest { AppMessageApi.privateUnread() } ?: return@launch
            ensureActive()
            if (current == accountId) _unread.update { it + (MessageTab.Private to result.count) }
        }
    }

    fun openTab(tab: MessageTab) {
        if (updateAccount()) pages.getValue(tab).load()
    }

    private fun refreshNotificationUnread() {
        notificationJob?.cancel()
        notificationJob = viewModelScope.launch {
            val result =
                optionalMessageRequest { AppMessageApi.notificationUnread() } ?: return@launch
            ensureActive()
            _unread.update {
                it + mapOf(
                    MessageTab.Reply to result.reply,
                    MessageTab.Mention to result.at,
                    MessageTab.Like to result.like,
                    MessageTab.System to result.system,
                )
            }
        }
    }

    private fun updateAccount(): Boolean {
        val current = if (LoginMapper.isLogin()) LoginMapper.getMid() else null
        if (accountId != current) {
            accountId = current
            notificationJob?.cancel()
            privateUnreadJob?.cancel()
            _unread.value = emptyMap()
            pages.values.forEach { it.clear() }
        }
        return current != null
    }
}
