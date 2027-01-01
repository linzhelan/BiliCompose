package top.suzhelan.bili.biz.login.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.suzhelan.bili.api.BiliResponse
import top.suzhelan.bili.api.ext.apiCall
import top.suzhelan.bili.biz.login.api.GeeTestApi
import top.suzhelan.bili.biz.login.model.Captcha
import top.suzhelan.bili.biz.login.model.SmsVerificationAttempt

internal data class CaptchaRequest(
    val attempt: SmsVerificationAttempt? = null,
    val response: BiliResponse<Captcha> = BiliResponse.Loading,
)

class GeeTestViewModel : ViewModel() {
    private val _captcha = MutableStateFlow(CaptchaRequest())
    internal val captcha = _captcha.asStateFlow()
    private var requestJob: Job? = null

    internal fun getGeeTestCaptcha(attempt: SmsVerificationAttempt) {
        requestJob?.cancel()
        _captcha.value.attempt?.cancel()
        _captcha.value = CaptchaRequest(attempt)
        requestJob = viewModelScope.launch {
            // 获取人机验证参数只用 captcha GET，不能用 sms/send 试探，否则可能提前发送短信。
            val response = apiCall {
                GeeTestApi().captcha()
            }
            val validatedResponse = if (response is BiliResponse.Success &&
                !SmsVerificationAttempt.isSupportedCaptcha(response.data)) {
                BiliResponse.Error(-1, "人机验证参数无效")
            } else {
                response
            }
            if (_captcha.value.attempt === attempt) {
                _captcha.value = CaptchaRequest(attempt, validatedResponse)
            }
        }
    }

    internal fun captchaFor(attempt: SmsVerificationAttempt): Captcha? {
        val request = _captcha.value
        return if (request.attempt === attempt)
            (request.response as? BiliResponse.Success)?.data
        else null
    }

    internal fun cancelCaptcha(attempt: SmsVerificationAttempt) {
        attempt.cancel()
        if (_captcha.value.attempt === attempt) {
            requestJob?.cancel()
            requestJob = null
            _captcha.value = CaptchaRequest()
        }
    }
}
