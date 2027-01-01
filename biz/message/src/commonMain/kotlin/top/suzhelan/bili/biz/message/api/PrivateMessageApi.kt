package top.suzhelan.bili.biz.message.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import top.suzhelan.bili.api.BiliWebClient
import top.suzhelan.bili.api.HttpJsonDecoder
import top.suzhelan.bili.biz.message.entity.ChatHistory
import top.suzhelan.bili.biz.message.entity.SentTextMessage
import top.suzhelan.bili.shared.navigation.SharedScreen
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal const val MAX_MESSAGE_BYTES = 2000

internal fun encodeTextMessage(text: String): String =
    buildJsonObject { put("content", text) }.toString()

internal fun textMessageError(text: String): String? = when {
    text.isBlank() -> "请输入消息"
    encodeTextMessage(text).encodeToByteArray().size > MAX_MESSAGE_BYTES -> "消息过长，无法发送（最多 2000 字节）"
    else -> null
}

internal interface PrivateMessageService {
    suspend fun history(conversation: SharedScreen.PrivateMessage, end: String?): ChatHistory
    suspend fun acknowledge(conversation: SharedScreen.PrivateMessage, sequence: String)
    suspend fun sendText(conversation: SharedScreen.PrivateMessage, accountId: Long, text: String): SentTextMessage
}

/** 私信发送 Web 接口见 bilibili-API-collect/docs/message/private_msg.md。
 * 读取与已读确认继续复用 App 网关，所有发送均由用户明确点击触发。 */
@OptIn(ExperimentalUuidApi::class)
internal class PrivateMessageApi(
    private val post: suspend (String, Long, Map<String, String>, Map<String, String>, String) -> JsonObject =
        BiliWebClient::postAuthenticatedForm,
    private val now: () -> Long = { Clock.System.now().epochSeconds },
    private val deviceId: String = Uuid.random().toString().uppercase(),
) : PrivateMessageService {
    override suspend fun history(conversation: SharedScreen.PrivateMessage, end: String?) =
        AppMessageApi.history(conversation, end)

    override suspend fun acknowledge(conversation: SharedScreen.PrivateMessage, sequence: String) =
        AppMessageApi.acknowledge(conversation, sequence)

    override suspend fun sendText(
        conversation: SharedScreen.PrivateMessage,
        accountId: Long,
        text: String,
    ): SentTextMessage {
        require(accountId > 0 && conversation.talkerId > 0 && conversation.sessionType in 1..2)
        require(conversation.sessionType != 1 || conversation.talkerId != accountId) { "不能给自己发送消息" }
        require(textMessageError(text) == null) { textMessageError(text).orEmpty() }
        val timestamp = now()
        val response = post(
            "https://api.vc.bilibili.com/web_im/v1/web_im/send_msg",
            accountId,
            mapOf(
                "w_sender_uid" to accountId.toString(),
                "w_receiver_id" to conversation.talkerId.toString(),
                "w_dev_id" to deviceId,
            ),
            mapOf(
                "msg[sender_uid]" to accountId.toString(),
                "msg[receiver_id]" to conversation.talkerId.toString(),
                "msg[receiver_type]" to conversation.sessionType.toString(),
                "msg[msg_type]" to "1",
                "msg[msg_status]" to "0",
                "msg[dev_id]" to deviceId,
                "msg[timestamp]" to timestamp.toString(),
                "msg[new_face_version]" to "1",
                "msg[content]" to encodeTextMessage(text),
                "build" to "0",
                "mobi_app" to "web",
            ),
            "https://message.bilibili.com/",
        )
        val data = response["data"] as? JsonObject ?: error("发送回执缺失")
        // msg_key 可超过 JavaScript 安全整数范围，始终按文本解析 uint64。
        val key = (data["msg_key"] as? JsonPrimitive)?.contentOrNull?.toULongOrNull()
            ?.takeIf { it > 0uL }?.toString() ?: error("发送回执缺少消息 ID")
        val returnedText = (data["msg_content"] as? JsonPrimitive)?.contentOrNull?.let {
            runCatching {
                (HttpJsonDecoder.parseToJsonElement(it) as? JsonObject)?.get("content") as? JsonPrimitive
            }.getOrNull()?.contentOrNull
        }
        val notice = ((data["key_hit_infos"] as? JsonObject)?.get("toast") as? JsonPrimitive)
            ?.contentOrNull.orEmpty()
        return SentTextMessage(key, returnedText ?: text, timestamp, notice)
    }
}
