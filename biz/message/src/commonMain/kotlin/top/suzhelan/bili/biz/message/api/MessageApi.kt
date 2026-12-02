package top.suzhelan.bili.biz.message.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.decodeFromJsonElement
import top.suzhelan.bili.api.BiliWebClient
import top.suzhelan.bili.api.HttpJsonDecoder
import top.suzhelan.bili.biz.message.entity.InboxMessage
import top.suzhelan.bili.biz.message.entity.LikeFeed
import top.suzhelan.bili.biz.message.entity.MessagePage
import top.suzhelan.bili.biz.message.entity.MessageTab
import top.suzhelan.bili.biz.message.entity.NotificationFeed
import top.suzhelan.bili.biz.message.entity.SystemNotice
import top.suzhelan.bili.biz.message.entity.SystemNoticeList
import top.suzhelan.bili.biz.message.entity.UserCard

class MessageApi {
    private val web = mapOf("build" to "0", "mobi_app" to "web")

    suspend fun inbox(tab: MessageTab, cursor: Map<String, String>): MessagePage<InboxMessage> =
        when (tab) {
            MessageTab.Private -> sessions(cursor)
            MessageTab.System -> systemNotices(cursor)
            else -> notifications(tab, cursor)
        }

    private suspend fun sessions(cursor: Map<String, String>): MessagePage<InboxMessage> {
        val data = AppMessageApi.sessions(cursor["end_ts"]?.toLong())
        val visible = data.sessions.filter { it.sessionType == 1 || it.sessionType == 2 }
        val userIds = visible.filter { it.sessionType == 1 && it.account == null }
            .map { it.talkerId }.distinct()
        val cards = if (userIds.isEmpty()) emptyMap() else optionalMessageRequest {
            webRequest<Map<String, UserCard>>(
                "$API/x/polymer/pc-electron/v1/user/cards",
                mapOf("uids" to userIds.joinToString(",")),
            )
        }.orEmpty()
        val next = data.nextEnd?.let { mapOf("end_ts" to it.toString()) }
        return MessagePage(visible.map { it.toMessage(cards[it.talkerId.toString()]) }, next)
    }

    private suspend fun notifications(
        tab: MessageTab,
        cursor: Map<String, String>,
    ): MessagePage<InboxMessage> {
        val feed: NotificationFeed
        val latest = if (tab == MessageTab.Like) {
            val likes = notificationFeed<LikeFeed>(tab, cursor)
            feed = likes.total
            likes.latest?.items.orEmpty().takeIf { cursor.isEmpty() }.orEmpty()
        } else {
            feed = notificationFeed(tab, cursor)
            emptyList()
        }
        val next =
            feed.cursor?.takeIf { it.isEnd.content == "false" || it.isEnd.content == "0" }?.let {
                mapOf(
                    "id" to requireNotNull(it.id).content,
                    "${tab.feed}_time" to requireNotNull(it.time).toString()
                )
            }
        return MessagePage(
            (latest + feed.items.orEmpty()).distinctBy { it.id.content }
                .sortedByDescending { it.time(tab) }.map { it.toMessage(tab) },
            next,
        )
    }

    private inline suspend fun <reified T> notificationFeed(
        tab: MessageTab,
        cursor: Map<String, String>,
    ): T = HttpJsonDecoder.decodeFromJsonElement(AppMessageApi.notificationFeed(tab.feed, cursor))

    private suspend fun systemNotices(cursor: Map<String, String>): MessagePage<InboxMessage> {
        val firstPage = cursor.isEmpty()
        val notices = if (firstPage) coroutineScope {
            val unified = async {
                webRequest<SystemNoticeList>(
                    "$SYSTEM/query_unified_notify",
                    mapOf("page_size" to "10"),
                ).items.orEmpty()
            }
            val personal = webRequest<SystemNoticeList>(
                "$SYSTEM/query_user_notify",
                mapOf("page_size" to "20"),
            ).items.orEmpty()
            (unified.await() + personal).distinctBy { it.id.content }
        } else {
            webRequest<List<SystemNotice>?>(
                "$SYSTEM/query_notify_list",
                cursor + ("data_type" to "1")
            )
                .orEmpty()
        }.sortedByDescending { it.cursor.content.toULongOrNull() }

        if (firstPage && notices.isNotEmpty()) optionalMessageRequest {
            BiliWebClient.get(
                "$SYSTEM/update_cursor",
                web + mapOf("cursor" to notices.first().cursor.content, "has_up" to "0"),
                referer = REFERER,
            )
        }
        return MessagePage(
            notices.map { it.toMessage() },
            notices.lastOrNull()?.let { mapOf("cursor" to it.cursor.content) },
        )
    }

    private inline suspend fun <reified T> webRequest(
        url: String,
        params: Map<String, String>,
    ): T {
        val response = BiliWebClient.get(url, web + params, referer = REFERER)
        val data = response["data"] ?: error("消息接口未返回数据")
        return HttpJsonDecoder.decodeFromJsonElement<T>(data)
    }

    private companion object {
        const val API = "https://api.bilibili.com"
        const val SYSTEM = "https://message.bilibili.com/x/sys-msg"
        const val REFERER = "https://message.bilibili.com/"
    }
}

suspend fun <T> optionalMessageRequest(request: suspend () -> T): T? = try {
    request()
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    null
}
