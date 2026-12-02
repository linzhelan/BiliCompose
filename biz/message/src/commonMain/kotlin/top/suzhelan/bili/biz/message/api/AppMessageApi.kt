@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package top.suzhelan.bili.biz.message.api

import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import top.suzhelan.bili.api.AppConfig
import top.suzhelan.bili.api.GrpcService
import top.suzhelan.bili.api.bodyBiliSuccess
import top.suzhelan.bili.api.getKtorClient
import top.suzhelan.bili.biz.message.entity.AckReply
import top.suzhelan.bili.biz.message.entity.AckRequest
import top.suzhelan.bili.biz.message.entity.AppHistory
import top.suzhelan.bili.biz.message.entity.AppSessions
import top.suzhelan.bili.biz.message.entity.ChatHistory
import top.suzhelan.bili.biz.message.entity.HistoryRequest
import top.suzhelan.bili.biz.message.entity.MessageSession
import top.suzhelan.bili.biz.message.entity.NotificationUnread
import top.suzhelan.bili.biz.message.entity.PrivateUnread
import top.suzhelan.bili.biz.message.entity.SessionAccount
import top.suzhelan.bili.biz.message.entity.SessionList
import top.suzhelan.bili.biz.message.entity.SessionsRequest
import top.suzhelan.bili.biz.message.entity.SingleUnread
import top.suzhelan.bili.biz.message.entity.SingleUnreadRequest
import top.suzhelan.bili.biz.message.entity.TotalUnread
import top.suzhelan.bili.biz.message.entity.TotalUnreadRequest
import top.suzhelan.bili.shared.auth.config.LoginMapper
import top.suzhelan.bili.shared.navigation.SharedScreen

object AppMessageApi {
    private const val IM_SERVICE = "bilibili.im.interface.v1.ImInterface"
    private const val IM_GATEWAY_SERVICE = "bilibili.im.gateway.interface.v1.ImGatewayApi"
    private const val SESSION_TYPE_UNFOLD = 1
    private val http by lazy { getKtorClient(AppConfig.API_BASE_URL, logRequests = false) }

    suspend fun notificationFeed(
        feed: String,
        cursor: Map<String, String>,
    ): JsonElement = withContext(Dispatchers.IO) {
        http.get("/x/msgfeed/$feed") {
            cursor.forEach { (name, value) -> parameter(name, value) }
        }.bodyBiliSuccess<JsonElement>().data
    }

    suspend fun notificationUnread(): NotificationUnread {
        val response: TotalUnread = call(
            "GetTotalUnread",
            TotalUnreadRequest(LoginMapper.getMid(), feedOn = 1, systemOn = 1),
        )
        val unread = checkNotNull(response.feed).counts
        return NotificationUnread(
            reply = unread["reply"]?.toInt() ?: 0,
            at = unread["at"]?.toInt() ?: 0,
            like = unread["like"]?.toInt() ?: 0,
            system = unread["sys_msg"]?.toInt() ?: response.system?.unread ?: 0,
        )
    }

    suspend fun privateUnread(): PrivateUnread {
        val response: SingleUnread = call("SingleUnread", SingleUnreadRequest(LoginMapper.getMid()))
        return PrivateUnread(
            following = response.following.toInt(),
            others = response.others.toInt(),
            followingNotices = response.followingNotices.toInt(),
            otherNotices = response.otherNotices.toInt(),
        )
    }

    suspend fun sessions(end: Long?): SessionList {
        val response: AppSessions = call(
            "GetSessions",
            SessionsRequest(end ?: 0L, size = 20, type = SESSION_TYPE_UNFOLD, sortRule = 2),
            service = IM_GATEWAY_SERVICE,
        )
        val nextEnd = response.nextEndBefore(end)
        check(response.hasMore == 0 || nextEnd != null) { "会话分页游标未前进" }
        return SessionList(
            response.items.map { session ->
                MessageSession(
                    talkerId = session.talkerId,
                    sessionType = session.type,
                    timestamp = session.timestamp,
                    unreadCount = session.unread,
                    unreadNotices = session.unreadNotices,
                    lastMessage = session.lastMessage?.toRecord(),
                    account = session.account?.let { SessionAccount(it.name, it.icon) },
                    groupName = session.groupName,
                    groupCover = session.groupCover,
                )
            },
            nextEnd,
        )
    }

    suspend fun history(conversation: SharedScreen.PrivateMessage, end: String?): ChatHistory {
        val response: AppHistory = call(
            "SyncFetchSessionMsgs",
            HistoryRequest(
                conversation.talkerId,
                conversation.sessionType,
                end?.toULong()?.toLong() ?: 0L,
                size = 20,
            ),
        )
        return ChatHistory(
            response.items.sortedByDescending { it.sequence.toULong() }.map { it.toRecord() },
            response.hasMore,
            JsonPrimitive(response.minSequence.toULong().toString()),
            JsonPrimitive(response.maxSequence.toULong().toString()),
        )
    }

    suspend fun acknowledge(conversation: SharedScreen.PrivateMessage, sequence: String) {
        call<AckRequest, AckReply>(
            "UpdateAck",
            AckRequest(
                conversation.talkerId,
                conversation.sessionType,
                sequence.toULong().toLong()
            ),
        )
    }

    private suspend inline fun <reified Req, reified Res> call(
        method: String,
        request: Req,
        service: String = IM_SERVICE,
    ): Res {
        val url = "https://${AppConfig.APP_BASE_URL}/$service/$method"
        return GrpcService.call(url, request)
    }
}

