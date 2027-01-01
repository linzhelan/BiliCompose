package top.suzhelan.bili.api.proto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
data class GrpcMetadata(
    @SerialName("access_key") @ProtoNumber(1) val accessKey: String,
    @SerialName("build") @ProtoNumber(4) val build: Int,
    @SerialName("buvid") @ProtoNumber(6) val buvid: String,
    @SerialName("mobi_app") @ProtoNumber(2) val mobiApp: String = "android",
    @SerialName("channel") @ProtoNumber(5) val channel: String = "bili",
    @SerialName("platform") @ProtoNumber(7) val platform: String = "android",
)

@Serializable
data class GrpcDevice(
    @SerialName("build") @ProtoNumber(2) val build: Int,
    @SerialName("buvid") @ProtoNumber(3) val buvid: String,
    @SerialName("app_id") @ProtoNumber(1) val appId: Int = 1,
    @SerialName("mobi_app") @ProtoNumber(4) val mobiApp: String = "android",
    @SerialName("platform") @ProtoNumber(5) val platform: String = "android",
    @SerialName("channel") @ProtoNumber(7) val channel: String = "bili",
)