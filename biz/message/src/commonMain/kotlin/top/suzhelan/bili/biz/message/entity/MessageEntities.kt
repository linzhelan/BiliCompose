package top.suzhelan.bili.biz.message.entity

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import top.suzhelan.bili.shared.navigation.SharedScreen

enum class MessageTab(val title: String, val feed: String = "") {
    Private("私信"),
    Reply("回复我的", "reply"),
    Mention("@ 我的", "at"),
    Like("收到的赞", "like"),
    System("系统通知"),
}

data class MessagePage<T>(
    val items: List<T>,
    val next: Map<String, String>? = null,
)

data class InboxMessage(
    val id: String,
    val title: String,
    val text: String = "",
    val reference: String = "",
    val time: String = "",
    val avatar: String = "",
    val cover: String = "",
    val unread: Int = 0,
    val target: SharedScreen? = null,
)

data class PrivateMessage(
    val id: String,
    val senderId: Long,
    val time: Long,
    val text: String,
    val image: String = "",
    val target: SharedScreen? = null,
)

/** 成功发送后用于立即展示，并通过服务端唯一消息 ID 与聊天记录去重。 */
data class SentTextMessage(val key: String, val text: String, val timestamp: Long, val notice: String = "")

@Serializable
data class NotificationUnread(
    @SerialName("reply") val reply: Int = 0,
    @SerialName("at") val at: Int = 0,
    @SerialName("like") val like: Int = 0,
    @SerialName("sys_msg") val system: Int = 0,
)

@Serializable
data class PrivateUnread(
    @SerialName("follow_unread") val following: Int = 0,
    @SerialName("unfollow_unread") val others: Int = 0,
    @SerialName("biz_msg_follow_unread") val followingNotices: Int = 0,
    @SerialName("biz_msg_unfollow_unread") val otherNotices: Int = 0,
) {
    val count get() = following + others + followingNotices + otherNotices
}

@Serializable
data class NotificationFeed(
    @SerialName("items") val items: List<NotificationItem>? = null,
    @SerialName("cursor") val cursor: NotificationCursor? = null,
)

@Serializable
data class LikeFeed(
    @SerialName("total") val total: NotificationFeed,
    @SerialName("latest") val latest: NotificationFeed? = null,
)

@Serializable
data class NotificationCursor(
    @SerialName("is_end") val isEnd: JsonPrimitive,
    @SerialName("id") val id: JsonPrimitive? = null,
    @SerialName("time") val time: Long? = null,
)

@Serializable
data class NotificationItem(
    @SerialName("id") val id: JsonPrimitive,
    @SerialName("user") val user: NotificationUser? = null,
    @SerialName("users") val users: List<NotificationUser>? = null,
    @SerialName("item") val item: NotificationSubject? = null,
    @SerialName("counts") val count: Int = 0,
    @SerialName("reply_time") val replyTime: Long = 0,
    @SerialName("at_time") val atTime: Long = 0,
    @SerialName("like_time") val likeTime: Long = 0,
)

@Serializable
data class NotificationUser(
    @SerialName("nickname") val name: String = "",
    @SerialName("avatar") val avatar: String = "",
)

@Serializable
data class NotificationSubject(
    @SerialName("title") val title: String = "",
    @SerialName("desc") val description: String = "",
    @SerialName("business") val business: String = "",
    @SerialName("image") val image: String = "",
    @SerialName("uri") val uri: String = "",
    @SerialName("source_content") val sourceContent: String = "",
    @SerialName("target_reply_content") val targetContent: String = "",
)

@Serializable
data class SystemNoticeList(
    @SerialName("system_notify_list") val items: List<SystemNotice>? = null,
)

@Serializable
data class SystemNotice(
    @SerialName("id") val id: JsonPrimitive,
    @SerialName("cursor") val cursor: JsonPrimitive,
    @SerialName("title") val title: String,
    @SerialName("content") val content: String,
    @SerialName("time_at") val timeAt: JsonPrimitive? = null,
)

data class SessionList(
    val sessions: List<MessageSession>,
    val nextEnd: Long?,
)

@Serializable
data class MessageSession(
    @SerialName("talker_id") val talkerId: Long,
    @SerialName("session_type") val sessionType: Int,
    @SerialName("session_ts") val timestamp: Long,
    @SerialName("unread_count") val unreadCount: Int,
    @SerialName("biz_msg_unread_count") val unreadNotices: Int = 0,
    @SerialName("last_msg") val lastMessage: ChatRecord? = null,
    @SerialName("account_info") val account: SessionAccount? = null,
    @SerialName("group_name") val groupName: String = "",
    @SerialName("group_cover") val groupCover: String = "",
)

@Serializable
data class SessionAccount(
    @SerialName("name") val name: String = "",
    @SerialName("pic_url") val image: String = "",
)

@Serializable
data class UserCard(
    @SerialName("name") val name: String = "",
    @SerialName("face") val face: String = "",
)

@Serializable
data class ChatHistory(
    @SerialName("messages") val messages: List<ChatRecord>?,
    @SerialName("has_more") val hasMore: Int,
    @SerialName("min_seqno") val minSeqno: JsonPrimitive,
    @SerialName("max_seqno") val maxSeqno: JsonPrimitive,
)

@Serializable
data class ChatRecord(
    @SerialName("sender_uid") val senderId: Long,
    @SerialName("msg_seqno") val sequence: JsonPrimitive,
    @SerialName("msg_type") val type: Int,
    @SerialName("msg_status") val status: Int = 0,
    @SerialName("timestamp") val timestamp: Long,
    @SerialName("content") val content: String,
    @SerialName("msg_key") val messageKey: JsonPrimitive? = null,
)

@Serializable
data class ChatContent(
    @SerialName("content") val text: String = "",
    @SerialName("text") val notice: String = "",
    @SerialName("title") val title: String = "",
    @SerialName("headline") val headline: String = "",
    @SerialName("url") val url: String = "",
    @SerialName("jump_url") val jumpUrl: String = "",
    @SerialName("pic_url") val picture: String = "",
    @SerialName("thumb") val thumbnail: String = "",
    @SerialName("cover") val cover: String = "",
    @SerialName("bvid") val bvid: String = "",
    @SerialName("source") val source: Int = 0,
    @SerialName("id") val id: JsonPrimitive? = null,
    @SerialName("rid") val rid: JsonPrimitive? = null,
)
