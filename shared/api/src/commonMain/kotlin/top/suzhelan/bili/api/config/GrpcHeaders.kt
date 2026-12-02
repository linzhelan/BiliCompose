@file:OptIn(ExperimentalSerializationApi::class)

package top.suzhelan.bili.api.config

import io.ktor.http.HttpHeaders
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToByteArray
import top.suzhelan.bili.api.config.BiliHeaders.buvid
import top.suzhelan.bili.api.httpProto
import top.suzhelan.bili.api.proto.GrpcDevice
import top.suzhelan.bili.api.proto.GrpcMetadata
import top.suzhelan.bili.shared.auth.config.LoginMapper
import kotlin.io.encoding.Base64


private inline fun <reified T> encodeHeader(value: T): String =
    Base64.encode(httpProto.encodeToByteArray(value)).trimEnd('=')

val grpcHeaders: MutableMap<String, String>
    get() {
        val result = mutableMapOf<String, String>()
        val accessKey = LoginMapper.getAccessKey()
        val mid = LoginMapper.getMid()
        val build = commonParams.getValue("build").toInt()
        if (LoginMapper.isLogin()) {
            result[HttpHeaders.Authorization] = "identify_v1 $accessKey"
            result["x-bili-mid"] = mid.toString()
        }
        result[HttpHeaders.UserAgent] = BiliHeaders.userAgent
        result["te"] = "trailers"
        result["bili-http-engine"] = "cronet"
        result["buvid"] = buvid
        result["te"] = "trailers"
        result["bili-http-engine"] = "cronet"
        result["buvid"] = buvid
        result["x-bili-aurora-eid"] = BiliHeaders.auroraEid(mid)
        result["x-bili-trace-id"] = BiliHeaders.traceId
        result["x-bili-fawkes-req-bin"] = BiliHeaders.Bin.fawkesReqBin
        result["x-bili-locale-bin"] = BiliHeaders.Bin.localBin
        result["x-bili-metadata-bin"] = encodeHeader(GrpcMetadata(accessKey, build, buvid))
        result["x-bili-device-bin"] = encodeHeader(GrpcDevice(build, buvid))
        result["x-bili-network-bin"] = ""
        result["x-bili-restriction-bin"] = ""
        result["x-bili-exps-bin"] = ""
        return result
    }