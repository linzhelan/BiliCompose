package top.suzhelan.bili.biz.message.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import top.suzhelan.bili.biz.message.api.AppMessageApi
import top.suzhelan.bili.biz.message.api.optionalMessageRequest
import top.suzhelan.bili.biz.message.api.toMessage
import top.suzhelan.bili.biz.message.entity.MessagePage
import top.suzhelan.bili.biz.message.entity.PrivateMessage
import top.suzhelan.bili.shared.auth.config.LoginMapper
import top.suzhelan.bili.shared.navigation.SharedScreen

class PrivateMessageViewModel(
    conversation: SharedScreen.PrivateMessage,
    accountId: Long,
) : ViewModel() {
    private var acknowledged: String? = null

    val messages = MessagePager(viewModelScope, PrivateMessage::id) { cursor ->
        val data = AppMessageApi.history(conversation, cursor["end_seqno"])
        val records = data.messages.orEmpty()
        val sequence = data.maxSeqno.content
        if (cursor.isEmpty() && records.isNotEmpty() && acknowledged != sequence) {
            viewModelScope.launch {
                if (!LoginMapper.isLogin() || LoginMapper.getMid() != accountId) return@launch
                optionalMessageRequest {
                    AppMessageApi.acknowledge(conversation, sequence)
                    acknowledged = sequence
                }
            }
        }
        MessagePage(
            items = records.filter { it.type != 5 && it.status != 2 }.map { it.toMessage() },
            next = if (data.hasMore != 0 && records.isNotEmpty()) {
                mapOf("end_seqno" to data.minSeqno.content)
            } else null,
        )
    }
}
