package top.suzhelan.bili.biz.message.api

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import top.suzhelan.bili.api.HttpJsonDecoder
import top.suzhelan.bili.biz.message.entity.ChatContent
import top.suzhelan.bili.biz.message.entity.ChatRecord
import top.suzhelan.bili.biz.message.entity.InboxMessage
import top.suzhelan.bili.biz.message.entity.MessageSession
import top.suzhelan.bili.biz.message.entity.MessageTab
import top.suzhelan.bili.biz.message.entity.NotificationItem
import top.suzhelan.bili.biz.message.entity.PrivateMessage
import top.suzhelan.bili.biz.message.entity.SystemNotice
import top.suzhelan.bili.biz.message.entity.UserCard
import top.suzhelan.bili.shared.common.util.TimeUtils
import top.suzhelan.bili.shared.navigation.SharedScreen

fun MessageSession.toMessage(card: UserCard?): InboxMessage {
    val title = account?.name.orEmpty().ifBlank {
        if (sessionType == 2) groupName.ifBlank { "粉丝团 $talkerId" }
        else card?.name.orEmpty().ifBlank { "用户 $talkerId" }
    }
    val avatar = account?.image.orEmpty().ifBlank {
        if (sessionType == 2) groupCover else card?.face.orEmpty()
    }
    val last = lastMessage?.toMessage()
    return InboxMessage(
        id = "$sessionType:$talkerId",
        title = title,
        text = last?.text.orEmpty(),
        time = (timestamp / 1_000_000).displayTime(),
        avatar = avatar.imageUrl(),
        unread = unreadCount + unreadNotices,
        target = SharedScreen.PrivateMessage(talkerId, sessionType, title),
    )
}

fun NotificationItem.time(tab: MessageTab): Long = when (tab) {
    MessageTab.Reply -> replyTime
    MessageTab.Mention -> atTime
    else -> likeTime
}

fun NotificationItem.toMessage(tab: MessageTab): InboxMessage {
    val author = user ?: users?.firstOrNull()
    val authorName = author?.name.orEmpty().ifBlank { "用户" }
    val action = when (tab) {
        MessageTab.Reply -> "回复了你"
        MessageTab.Mention -> "@ 了你"
        else -> if (count > 1) "等 $count 人赞了你" else "赞了你"
    }
    return InboxMessage(
        id = id.content,
        title = if (tab == MessageTab.Like && count > 1) "$authorName$action" else "$authorName $action",
        text = item?.sourceContent.orEmpty().ifBlank { item?.targetContent.orEmpty() },
        reference = item?.title.orEmpty().ifBlank { item?.description.orEmpty() },
        avatar = author?.avatar.orEmpty().imageUrl(),
        cover = item?.image.orEmpty().imageUrl(),
        time = time(tab).displayTime(),
        target = messageTarget(item?.uri.orEmpty()),
    )
}

fun SystemNotice.toMessage(): InboxMessage {
    val webText = if (content.startsWith('{')) {
        val json = runCatching { HttpJsonDecoder.parseToJsonElement(content) }.getOrNull()
        ((json as? JsonObject)?.get("web") as? JsonPrimitive)?.content ?: content
    } else content
    val time = timeAt?.content.orEmpty()
    val timestamp = time.toLongOrNull()
    return InboxMessage(
        id = id.content,
        title = title,
        text = noticeLink.replace(webText, "$1"),
        time = if (timestamp == null) time.take(16).replace('T', ' ')
        else (if (timestamp >= 100_000_000_000) timestamp / 1000 else timestamp).displayTime(),
    )
}

fun ChatRecord.toMessage(): PrivateMessage {
    // msg_key 是消息唯一 ID，发送回执与历史消息使用同一条列表键，避免重复。
    val id = messageKey?.content?.takeIf { it.toULongOrNull()?.let { value -> value > 0uL } == true }
        ?.let { "key:$it" } ?: "seq:${sequence.content}"
    if (type == 5 || status == 1 || status == 2) {
        return PrivateMessage(id, senderId, timestamp, "消息已撤回")
    }
    val payload = try {
        HttpJsonDecoder.decodeFromString<ChatContent>(content)
    } catch (_: SerializationException) {
        ChatContent()
    }
    val text = when (type) {
        1 -> payload.text.ifBlank { "文字消息" }
        2 -> "图片"
        6 -> "表情"
        7, 11, 12, 13, 14 -> payload.headline.ifBlank { payload.title }.ifBlank { "分享内容" }
        else -> listOf(payload.title, payload.notice.ifBlank { payload.text })
            .filter { it.isNotBlank() }.joinToString("\n").ifBlank { "暂不支持显示此类消息" }
    }
    val image = when (type) {
        2, 6 -> payload.url
        7 -> payload.thumbnail
        11, 12, 14 -> payload.cover
        13 -> payload.picture
        else -> ""
    }
    val target = when {
        type == 11 || type == 7 && payload.source == 5 -> {
            val bvid = payload.bvid.takeIf { it.isNotBlank() }
            val aid = (if (type == 11) payload.rid else payload.id)?.content?.toLongOrNull()
            if (bvid != null || aid != null) SharedScreen.VideoPlayer(
                bvid = bvid,
                aid = aid
            ) else null
        }

        type == 7 && payload.source == 11 -> payload.id?.content?.let {
            SharedScreen.DynamicDetail(
                it
            )
        }

        type in listOf(7, 13, 14) -> messageTarget(payload.jumpUrl.ifBlank { payload.url })
        else -> null
    }
    return PrivateMessage(id, senderId, timestamp, text, image.imageUrl(), target)
}

private fun Long.displayTime() = if (this > 0) TimeUtils.formatTimeAgo(this) else ""

private fun String.imageUrl() = when {
    startsWith("//") -> "https:$this"
    startsWith("http://") -> "https://${removePrefix("http://")}"
    else -> this
}

private val noticeLink = Regex("""#\{([^}]+)\}\{[^}]*\}""")
private val videoLink = Regex(
    """^(?:(?:https?:)?//(?:www\.|m\.)?bilibili\.com/video/|bilibili://video/)(BV[a-zA-Z0-9]+|(?:av)?\d+)""",
)
private val dynamicLink =
    Regex("""^(?:https?:)?//(?:t\.bilibili\.com/|www\.bilibili\.com/opus/)(\d+)""")

private fun messageTarget(uri: String): SharedScreen? {
    val video = videoLink.find(uri)?.groupValues?.get(1)
    if (video != null) {
        return if (video.startsWith("BV")) SharedScreen.VideoPlayer(bvid = video)
        else SharedScreen.VideoPlayer(aid = video.removePrefix("av").toLongOrNull() ?: return null)
    }
    val dynamic = dynamicLink.find(uri)?.groupValues?.get(1)
    return dynamic?.let { SharedScreen.DynamicDetail(it) }
}
