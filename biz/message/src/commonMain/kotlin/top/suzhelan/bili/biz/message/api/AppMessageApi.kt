@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package top.suzhelan.bili.biz.message.api

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import top.suzhelan.bili.api.AppConfig
import top.suzhelan.bili.api.bodyBiliSuccess
import top.suzhelan.bili.api.config.BiliHeaders
import top.suzhelan.bili.api.config.commonParams
import top.suzhelan.bili.api.getKtorClient
import top.suzhelan.bili.biz.message.entity.ChatHistory
import top.suzhelan.bili.biz.message.entity.ChatRecord
import top.suzhelan.bili.biz.message.entity.MessageSession
import top.suzhelan.bili.biz.message.entity.NotificationUnread
import top.suzhelan.bili.biz.message.entity.PrivateUnread
import top.suzhelan.bili.biz.message.entity.SessionAccount
import top.suzhelan.bili.biz.message.entity.SessionList
import top.suzhelan.bili.shared.auth.config.LoginMapper
import top.suzhelan.bili.shared.common.logger.LogUtils
import top.suzhelan.bili.shared.navigation.SharedScreen
import kotlin.io.encoding.Base64

object AppMessageApi {
    private val proto = ProtoBuf { encodeDefaults = true }
    private val http by lazy { getKtorClient(AppConfig.API_BASE_URL, logRequests = false) }
    private val grpc by lazy {
        HttpClient {
            followRedirects = false
            install(HttpTimeout) { requestTimeoutMillis = 5_000 }
        }
    }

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
        LogUtils.d(LOG_TAG, "GetSessions 分页请求 append=${end != null}")
        val response: AppSessions = call(
            "GetSessions",
            SessionsRequest(end ?: 0L, size = 20, type = SESSION_TYPE_UNFOLD, sortRule = 2),
            service = IM_GATEWAY_SERVICE,
        )
        val nextEnd = response.nextEndBefore(end)
        LogUtils.d(
            LOG_TAG,
            "GetSessions 分页结果 count=${response.items.size}, hasMore=${response.hasMore}, cursorAdvanced=${nextEnd != null}",
        )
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
        val payload = proto.encodeToByteArray(request)
        val packet = Buffer().apply {
            writeByte(0)
            writeInt(payload.size)
            write(payload)
        }.readByteArray()
        val params = commonParams
        val accessKey = params.getValue("access_key")
        val build = params.getValue("build").toInt()
        val mid = LoginMapper.getMid()
        val buvid = BiliHeaders.buvid
        val rpc = "$service/$method"
        LogUtils.d(LOG_TAG, "gRPC REQUEST: $rpc")
        val response = grpc.post("https://${AppConfig.APP_BASE_URL}/$rpc") {
            contentType(ContentType("application", "grpc"))
            header(HttpHeaders.Authorization, "identify_v1 $accessKey")
            header(HttpHeaders.UserAgent, BiliHeaders.userAgent)
            header("te", "trailers")
            header("bili-http-engine", "cronet")
            header("buvid", buvid)
            header("x-bili-mid", mid)
            header("x-bili-aurora-eid", BiliHeaders.auroraEid(mid))
            header("x-bili-trace-id", BiliHeaders.traceId)
            header("x-bili-fawkes-req-bin", BiliHeaders.Bin.fawkesReqBin)
            header("x-bili-locale-bin", BiliHeaders.Bin.localBin)
            header("x-bili-metadata-bin", encodeHeader(GrpcMetadata(accessKey, build, buvid)))
            header("x-bili-device-bin", encodeHeader(GrpcDevice(build, buvid)))
            header("x-bili-network-bin", "")
            header("x-bili-restriction-bin", "")
            header("x-bili-exps-bin", "")
            setBody(packet)
        }
        val status = response.headers["grpc-status"]
        LogUtils.d(LOG_TAG, "gRPC RESPONSE: $rpc HTTP ${response.status.value}, status=$status")
        check(response.status.isSuccess()) { "App 消息请求失败（HTTP ${response.status.value}）" }
        check(status == null || status == "0") { "App 消息请求失败（gRPC $status）" }
        // App 网关使用一条未压缩的 unary 消息；错误响应没有消息帧。
        val body = Buffer().apply { write(response.bodyAsBytes()) }
        check(body.size >= 5 && body.readByte() == 0.toByte()) { "App 消息响应无效" }
        check(body.readInt().toLong() == body.size) { "App 消息帧长度无效" }
        return proto.decodeFromByteArray<Res>(body.readByteArray())
    }

    private inline fun <reified T> encodeHeader(value: T): String =
        Base64.Default.encode(proto.encodeToByteArray(value)).trimEnd('=')

    private const val LOG_TAG = "AppMessageApi"
    private const val IM_SERVICE = "bilibili.im.interface.v1.ImInterface"
    private const val IM_GATEWAY_SERVICE = "bilibili.im.gateway.interface.v1.ImGatewayApi"
    private const val SESSION_TYPE_UNFOLD = 1
}

@Serializable
private data class GrpcMetadata(
    @SerialName("access_key") @ProtoNumber(1) val accessKey: String,
    @SerialName("build") @ProtoNumber(4) val build: Int,
    @SerialName("buvid") @ProtoNumber(6) val buvid: String,
    @SerialName("mobi_app") @ProtoNumber(2) val mobiApp: String = "android",
    @SerialName("channel") @ProtoNumber(5) val channel: String = "bili",
    @SerialName("platform") @ProtoNumber(7) val platform: String = "android",
)

@Serializable
private data class GrpcDevice(
    @SerialName("build") @ProtoNumber(2) val build: Int,
    @SerialName("buvid") @ProtoNumber(3) val buvid: String,
    @SerialName("app_id") @ProtoNumber(1) val appId: Int = 1,
    @SerialName("mobi_app") @ProtoNumber(4) val mobiApp: String = "android",
    @SerialName("platform") @ProtoNumber(5) val platform: String = "android",
    @SerialName("channel") @ProtoNumber(7) val channel: String = "bili",
)

@Serializable
private data class TotalUnreadRequest(
    @SerialName("uid") @ProtoNumber(3) val uid: Long,
    @SerialName("msgfeed_on") @ProtoNumber(6) val feedOn: Int,
    @SerialName("sysup_on") @ProtoNumber(7) val systemOn: Int,
)

@Serializable
private data class TotalUnread(
    @SerialName("msg_feed_unread") @ProtoNumber(2) val feed: FeedUnread? = null,
    @SerialName("sys_msg_interface_last_msg") @ProtoNumber(3) val system: SystemUnread? = null,
)

@Serializable
private data class FeedUnread(
    @SerialName("unread") @ProtoNumber(1) val counts: Map<String, Long> = emptyMap(),
)

@Serializable
private data class SystemUnread(
    @SerialName("unread") @ProtoNumber(1) val unread: Int = 0,
)

@Serializable
private data class SingleUnreadRequest(@SerialName("uid") @ProtoNumber(3) val uid: Long)

@Serializable
private data class SingleUnread(
    @SerialName("unfollow_unread") @ProtoNumber(1) val others: Long = 0,
    @SerialName("follow_unread") @ProtoNumber(2) val following: Long = 0,
    @SerialName("biz_msg_unfollow_unread") @ProtoNumber(6) val otherNotices: Long = 0,
    @SerialName("biz_msg_follow_unread") @ProtoNumber(7) val followingNotices: Long = 0,
)

@Serializable
private data class SessionsRequest(
    @SerialName("end_ts") @ProtoNumber(2) val end: Long,
    @SerialName("size") @ProtoNumber(3) val size: Int,
    @SerialName("session_type") @ProtoNumber(4) val type: Int,
    @SerialName("sort_rule") @ProtoNumber(7) val sortRule: Int,
)

@Serializable
private data class AppSessions(
    @SerialName("session_list") @ProtoNumber(1) val items: List<AppSession> = emptyList(),
    @SerialName("has_more") @ProtoNumber(2) val hasMore: Int = 0,
) {
    fun nextEndBefore(end: Long?): Long? {
        if (hasMore == 0) return null
        return items.lastOrNull { it.timestamp > 0 && (end == null || it.timestamp < end) }?.timestamp
    }
}

@Serializable
private data class AppSession(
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
private data class AppAccount(
    @SerialName("name") @ProtoNumber(1) val name: String = "",
    @SerialName("pic_url") @ProtoNumber(2) val icon: String = "",
)

@Serializable
private data class HistoryRequest(
    @SerialName("talker_id") @ProtoNumber(1) val talkerId: Long,
    @SerialName("session_type") @ProtoNumber(2) val type: Int,
    @SerialName("end_seqno") @ProtoNumber(3) val end: Long,
    @SerialName("size") @ProtoNumber(5) val size: Int,
)

@Serializable
private data class AppHistory(
    @SerialName("messages") @ProtoNumber(1) val items: List<AppRecord> = emptyList(),
    @SerialName("has_more") @ProtoNumber(2) val hasMore: Int = 0,
    @SerialName("min_seqno") @ProtoNumber(3) val minSequence: Long = 0,
    @SerialName("max_seqno") @ProtoNumber(4) val maxSequence: Long = 0,
)

@Serializable
private data class AppRecord(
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
private data class AckRequest(
    @SerialName("talker_id") @ProtoNumber(1) val talkerId: Long,
    @SerialName("session_type") @ProtoNumber(2) val type: Int,
    @SerialName("ack_seqno") @ProtoNumber(3) val sequence: Long,
)

@Serializable
private class AckReply
