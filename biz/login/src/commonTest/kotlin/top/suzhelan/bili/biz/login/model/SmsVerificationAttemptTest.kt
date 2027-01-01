package top.suzhelan.bili.biz.login.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SmsVerificationAttemptTest {
    private val recipient = SmsRecipient("86", "12345678901")
    private val captcha = Captcha(Geetest("challenge", "gt"), Tencent(""), "token", "geetest")
    private val proof = VerifySuccessResult("challenge01", "validated", "validated|jordan")
    private fun event(type: String, result: VerifySuccessResult? = null) =
        VerifyResult(result, type, 1)

    @Test
    fun initializingOrLoadingDoesNotPermitSending() {
        val attempt = SmsVerificationAttempt(recipient)
        assertEquals(SmsVerificationOutcome.Pending, attempt.accept(captcha, event("init")))
        assertEquals(SmsVerificationOutcome.Failed, attempt.accept(captcha, event("success", proof)))
    }

    @Test
    fun onlyVerifiedCurrentChallengeAllowsOneSendWithOriginalRecipient() {
        val attempt = SmsVerificationAttempt(recipient)
        assertEquals(SmsVerificationOutcome.Pending, attempt.accept(captcha, event("ready")))
        val result = assertIs<SmsVerificationOutcome.Verified>(attempt.accept(captcha, event("success", proof)))
        assertEquals(VerifiedSmsRequest(recipient, captcha.token, proof), result.request)
        assertEquals(SmsVerificationOutcome.Pending, attempt.accept(captcha, event("success", proof)))
    }

    @Test
    fun canceledOrClosedChallengeIgnoresLateSuccess() {
        val dismissed = SmsVerificationAttempt(recipient)
        dismissed.accept(captcha, event("ready"))
        dismissed.cancel()
        assertEquals(SmsVerificationOutcome.Pending, dismissed.accept(captcha, event("success", proof)))

        val closed = SmsVerificationAttempt(recipient)
        closed.accept(captcha, event("ready"))
        assertEquals(SmsVerificationOutcome.Closed, closed.accept(captcha, event("close")))
        assertEquals(SmsVerificationOutcome.Pending, closed.accept(captcha, event("success", proof)))
    }

    @Test
    fun failedChallengeIgnoresLateSuccess() {
        val attempt = SmsVerificationAttempt(recipient)
        attempt.accept(captcha, event("ready"))
        assertEquals(SmsVerificationOutcome.Failed, attempt.accept(captcha, event("error")))
        assertEquals(SmsVerificationOutcome.Pending, attempt.accept(captcha, event("success", proof)))
    }

    @Test
    fun staleCaptchaAndMissingProofFailClosed() {
        val different = SmsVerificationAttempt(recipient)
        different.accept(captcha, event("ready"))
        assertEquals(SmsVerificationOutcome.Failed,
            different.accept(captcha.copy(token = "other"), event("success", proof)))

        for (invalid in listOf(null, proof.copy(geetestChallenge = ""),
            proof.copy(geetestValidate = ""), proof.copy(geetestSeccode = ""))) {
            val attempt = SmsVerificationAttempt(recipient)
            attempt.accept(captcha, event("ready"))
            assertEquals(SmsVerificationOutcome.Failed, attempt.accept(captcha, event("success", invalid)))
        }
    }

    @Test
    fun unsupportedOrIncompleteChallengeCannotBecomeReady() {
        for (invalid in listOf(captcha.copy(token = ""), captcha.copy(type = "tencent"),
            captcha.copy(geetest = Geetest("", "gt")))) {
            val attempt = SmsVerificationAttempt(recipient)
            attempt.accept(invalid, event("ready"))
            assertEquals(SmsVerificationOutcome.Failed, attempt.accept(invalid, event("success", proof)))
        }
    }
}
