package top.suzhelan.bili.biz.message.entity

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.protobuf.ProtoNumber


@Serializable
data class TotalUnreadRequest(
    @SerialName("uid") @ProtoNumber(3) val uid: Long,
    @SerialName("msgfeed_on") @ProtoNumber(6) val feedOn: Int,
    @SerialName("sysup_on") @ProtoNumber(7) val systemOn: Int,
)

@Serializable
data class TotalUnread(
    @SerialName("msg_feed_unread") @ProtoNumber(2) val feed: FeedUnread? = null,
    @SerialName("sys_msg_interface_last_msg") @ProtoNumber(3) val system: SystemUnread? = null,
)

@Serializable
data class FeedUnread(
    @SerialName("unread") @ProtoNumber(1) val counts: Map<String, Long> = emptyMap(),
)

@Serializable
data class SystemUnread(
    @SerialName("unread") @ProtoNumber(1) val unread: Int = 0,
)

@Serializable
data class SingleUnreadRequest(@SerialName("uid") @ProtoNumber(3) val uid: Long)

@Serializable
data class SingleUnread(
    @SerialName("unfollow_unread") @ProtoNumber(1) val others: Long = 0,
    @SerialName("follow_unread") @ProtoNumber(2) val following: Long = 0,
    @SerialName("biz_msg_unfollow_unread") @ProtoNumber(6) val otherNotices: Long = 0,
    @SerialName("biz_msg_follow_unread") @ProtoNumber(7) val followingNotices: Long = 0,
)

@Serializable
data class SessionsRequest(
    @SerialName("end_ts") @ProtoNumber(2) val end: Long,
    @SerialName("size") @ProtoNumber(3) val size: Int,
    @SerialName("session_type") @ProtoNumber(4) val type: Int,
    @SerialName("sort_rule") @ProtoNumber(7) val sortRule: Int,
)

@Serializable
data class AppSessions(
    @SerialName("session_list") @ProtoNumber(1) val items: List<AppSession> = emptyList(),
    @SerialName("has_more") @ProtoNumber(2) val hasMore: Int = 0,
) {
    fun nextEndBefore(end: Long?): Long? {
        if (hasMore == 0) return null
        return items.lastOrNull { it.timestamp > 0 && (end == null || it.timestamp < end) }?.timestamp
    }
}

@Serializable
data class AppSession(
    @SerialName("talker_id") @ProtoNumber(1) val talkerId: Long = 0,
    @SerialName("session_type") @ProtoNumber(2) val type: Int = 0,
    @SerialName("group_name") @ProtoNumber(5) val groupName: String = "",
    @SerialName("group_cover") @ProtoNumber(6) val groupCover: String = "",
    @SerialName("session_ts") @ProtoNumber(11) val timestamp: Long = 0,
    @SerialName("unread_count") @ProtoNumber(12) val unread: Int = 0,
    @SerialName("last_msg") @ProtoNumber(13) val lastMessage: AppRecord? = null,
    @SerialName("account_info") @ProtoNumber(24) val account: AppAccount? = null,
    @SerialName("biz_msg_unread_count") @ProtoNumber(26) val unreadNotices: Int = 0,
)

@Serializable
data class AppAccount(
    @SerialName("name") @ProtoNumber(1) val name: String = "",
    @SerialName("pic_url") @ProtoNumber(2) val icon: String = "",
)

@Serializable
data class HistoryRequest(
    @SerialName("talker_id") @ProtoNumber(1) val talkerId: Long,
    @SerialName("session_type") @ProtoNumber(2) val type: Int,
    @SerialName("end_seqno") @ProtoNumber(3) val end: Long,
    @SerialName("size") @ProtoNumber(5) val size: Int,
)

@Serializable
data class AppHistory(
    @SerialName("messages") @ProtoNumber(1) val items: List<AppRecord> = emptyList(),
    @SerialName("has_more") @ProtoNumber(2) val hasMore: Int = 0,
    @SerialName("min_seqno") @ProtoNumber(3) val minSequence: Long = 0,
    @SerialName("max_seqno") @ProtoNumber(4) val maxSequence: Long = 0,
)

@Serializable
data class AppRecord(
    @SerialName("sender_uid") @ProtoNumber(1) val senderId: Long = 0,
    @SerialName("msg_type") @ProtoNumber(5) val type: Int = 0,
    @SerialName("content") @ProtoNumber(6) val content: String = "",
    @SerialName("msg_seqno") @ProtoNumber(7) val sequence: Long = 0,
    @SerialName("timestamp") @ProtoNumber(8) val timestamp: Long = 0,
    @SerialName("msg_status") @ProtoNumber(12) val status: Int = 0,
    @SerialName("msg_key") @ProtoNumber(11) val key: Long = 0,
) {
    fun toRecord() = ChatRecord(
        senderId,
        JsonPrimitive(sequence.toULong().toString()),
        type,
        status,
        timestamp,
        content,
        key.takeIf { it != 0L }?.let { JsonPrimitive(it.toULong().toString()) },
    )
}

@Serializable
data class AckRequest(
    @SerialName("talker_id") @ProtoNumber(1) val talkerId: Long,
    @SerialName("session_type") @ProtoNumber(2) val type: Int,
    @SerialName("ack_seqno") @ProtoNumber(3) val sequence: Long,
)

@Serializable
class AckReply
