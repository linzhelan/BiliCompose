@file:OptIn(ExperimentalSerializationApi::class)

package top.suzhelan.bili.api

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import top.suzhelan.bili.api.config.grpcHeaders
import top.suzhelan.bili.shared.common.logger.LogUtils

val httpProto = ProtoBuf {
    encodeDefaults = true
}

object GrpcService {

    const val TAG = "GrpcService"

    val grpc by lazy {
        HttpClient {
            //设置请求超时时间
            install(HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 10000
                socketTimeoutMillis = 10000
            }
        }
    }

    suspend inline fun <reified Req, reified Res> call(
        url: String,
        requestBody: Req,
    ): Res {
        LogUtils.d(TAG, "$url Proto请求: ${HttpJsonDecoder.encodeToString(requestBody)}")
        val payload = httpProto.encodeToByteArray(requestBody)
        val packet = Buffer().apply {
            writeByte(0)
            writeInt(payload.size)
            write(payload)
        }.readByteArray()
        val response = grpc.post(url) {
            contentType(ContentType("application", "grpc"))
            for ((key, value) in grpcHeaders) {
                header(key, value)
            }
            setBody(packet)
        }
        val status = response.headers["grpc-status"]
        check(response.status.isSuccess()) { "App 消息请求失败（HTTP ${response.status.value}）" }
        check(status == null || status == "0") { "App 消息请求失败（gRPC $status）" }
        // App 网关使用一条未压缩的 unary 消息；错误响应没有消息帧。
        val body = Buffer().apply { write(response.bodyAsBytes()) }
        check(body.size >= 5 && body.readByte() == 0.toByte()) { "App 消息响应无效" }
        check(body.readInt().toLong() == body.size) { "App 消息帧长度无效" }
        val res = httpProto.decodeFromByteArray<Res>(body.readByteArray())
        LogUtils.d(TAG, "$url Proto响应: ${HttpJsonDecoder.encodeToString(res)}")
        return res
    }
}
