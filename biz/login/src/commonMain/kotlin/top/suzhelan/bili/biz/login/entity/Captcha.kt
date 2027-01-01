package top.suzhelan.bili.biz.login.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Captcha(
    @SerialName("geetest")
    val geetest: Geetest,
    @SerialName("tencent")
    val tencent: Tencent,
    @SerialName("token")
    val token: String,
    @SerialName("type")
    val type: String
)

@Serializable
data class Geetest(
    @SerialName("challenge")
    val challenge: String,
    @SerialName("gt")
    val gt: String
)

@Serializable
data class Tencent(
    @SerialName("appid")
    val appid: String
)

@Serializable
data class VerifyResult(
    @SerialName("data")
    val data: VerifySuccessResult?,
    @SerialName("eventType")
    val eventType: String,
    @SerialName("timestamp")
    val timestamp: Long
)

@Serializable
data class VerifySuccessResult(
    @SerialName("geetest_challenge")
    val geetestChallenge: String,
    @SerialName("geetest_seccode")
    val geetestSeccode: String,
    @SerialName("geetest_validate")
    val geetestValidate: String
)

