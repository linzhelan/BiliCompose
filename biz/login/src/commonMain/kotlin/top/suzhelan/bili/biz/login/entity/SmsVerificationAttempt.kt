package top.suzhelan.bili.biz.login.model

internal data class SmsRecipient(val cid: String, val tel: String)

internal data class VerifiedSmsRequest(
    val recipient: SmsRecipient,
    val token: String,
    val proof: VerifySuccessResult,
)

internal sealed interface SmsVerificationOutcome {
    data object Pending : SmsVerificationOutcome
    data object Failed : SmsVerificationOutcome
    data object Closed : SmsVerificationOutcome
    data class Verified(val request: VerifiedSmsRequest) : SmsVerificationOutcome
}

/**
 * 每次申请绑定一个手机号和一份验证码；仅当前 WebView 就绪后一次有效的成功回调可发送短信。
 */
internal class SmsVerificationAttempt(private val recipient: SmsRecipient) {
    private var readyCaptcha: Captcha? = null
    private var finished = false

    fun accept(captcha: Captcha?, result: VerifyResult): SmsVerificationOutcome {
        if (finished) return SmsVerificationOutcome.Pending

        return when (result.eventType) {
            "ready" -> {
                if (captcha != null && isSupportedCaptcha(captcha)) {
                    readyCaptcha = captcha
                }
                SmsVerificationOutcome.Pending
            }
            "success" -> {
                val proof = result.data
                val ready = readyCaptcha
                // 无 ready、不同验证码或缺少验证凭证的 success 事件均不得发送短信。
                if (ready == null || ready != captcha || proof == null ||
                    proof.geetestChallenge.isBlank() || proof.geetestValidate.isBlank() ||
                    proof.geetestSeccode.isBlank()) {
                    cancel()
                    SmsVerificationOutcome.Failed
                } else {
                    cancel()
                    SmsVerificationOutcome.Verified(VerifiedSmsRequest(recipient, ready.token, proof))
                }
            }
            "error" -> {
                cancel()
                SmsVerificationOutcome.Failed
            }
            "close" -> {
                cancel()
                SmsVerificationOutcome.Closed
            }
            else -> SmsVerificationOutcome.Pending
        }
    }

    fun cancel() {
        readyCaptcha = null
        finished = true
    }

    companion object {
        fun isSupportedCaptcha(captcha: Captcha): Boolean =
            captcha.type == "geetest" && captcha.token.isNotBlank() &&
                captcha.geetest.gt.isNotBlank() && captcha.geetest.challenge.isNotBlank()
    }
}
