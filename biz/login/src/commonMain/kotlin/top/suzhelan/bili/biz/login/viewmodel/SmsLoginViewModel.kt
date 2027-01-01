package top.suzhelan.bili.biz.login.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.suzhelan.bili.api.BiliResponse
import top.suzhelan.bili.api.ext.apiCall
import top.suzhelan.bili.biz.login.api.SmsLoginApi
import top.suzhelan.bili.biz.login.model.CountryList
import top.suzhelan.bili.biz.login.model.SendSmsLoginCodeResult
import top.suzhelan.bili.biz.login.model.SmsRecipient
import top.suzhelan.bili.biz.login.model.VerifiedSmsRequest
import top.suzhelan.bili.shared.auth.config.LoginMapper
import top.suzhelan.bili.shared.auth.entity.LoginResult


class SmsLoginViewModel : ViewModel() {
    private val smsLoginApi = SmsLoginApi()
    private val _countryList = MutableStateFlow<BiliResponse<CountryList>>(BiliResponse.Loading)
    val countryList = _countryList.asStateFlow()
    fun getCountryCode() = viewModelScope.launch {
        _countryList.value = apiCall {
            smsLoginApi.getCountryCode()
        }
    }

    private val _sendSmsResult =
        MutableStateFlow<BiliResponse<SendSmsLoginCodeResult>>(BiliResponse.Loading)
    val sendSmsResult = _sendSmsResult.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    internal val isSending = _isSending.asStateFlow()
    private val _sentRecipient = MutableStateFlow<SmsRecipient?>(null)
    internal val sentRecipient = _sentRecipient.asStateFlow()

    private val _sendCountdown = MutableStateFlow(0)
    val sendCountdown = _sendCountdown.asStateFlow()

    internal fun sendSms(request: VerifiedSmsRequest) {
        if (_isSending.value || _sendCountdown.value != 0) return
        _isSending.value = true
        _sentRecipient.value = null
        _sendSmsResult.value = BiliResponse.Loading
        viewModelScope.launch {
            try {
                val response = apiCall {
                    val result = smsLoginApi.sendSms(
                        request.recipient.cid,
                        request.recipient.tel,
                        request.token,
                        request.proof.geetestChallenge,
                        request.proof.geetestValidate,
                        request.proof.geetestSeccode
                    )
                    if (result.code != 0) BiliResponse.Error(result.code, result.message)
                    else if (result.data.captchaKey.isBlank()) {
                        // 服务端未确认发送成功，用户需重新完成验证，不自动重试短信接口。
                        BiliResponse.Error(2406, "验证未完成")
                    } else result
                }
                if (response is BiliResponse.Success) {
                    _sentRecipient.value = request.recipient
                    _sendCountdown.value = 60
                }
                _sendSmsResult.value = response
            } finally {
                _isSending.value = false
            }
            if (_sendCountdown.value > 0) {
                for (i in 59 downTo 0) {
                    delay(1000)
                    _sendCountdown.value = i
                }
            }
        }
    }

    private val _loginResult = MutableStateFlow<BiliResponse<LoginResult>>(BiliResponse.Loading)
    val loginResult = _loginResult.asStateFlow()

    /**
     * 最后一步 进行登录并保存登录凭证
     */
    fun login(
        cid: String, // 国际冠字码
        tel: String, // 手机号码
        code: String,
        captchaKey: String,
    ) = viewModelScope.launch {
        try {
            if (_sentRecipient.value != SmsRecipient(cid, tel) ||
                (_sendSmsResult.value as? BiliResponse.Success)?.data?.captchaKey != captchaKey) {
                return@launch
            }
            val loginResultRes = smsLoginApi.smsLogin(
                cid,
                tel,
                code,
                captchaKey
            )
            if (loginResultRes.code == 0) {
                _loginResult.value = loginResultRes
            } else {
                _loginResult.value = BiliResponse.Error(
                    loginResultRes.code,
                    loginResultRes.message
                )
            }
            //保存登录凭证
            if (_loginResult.value is BiliResponse.Success) {
                LoginMapper.clear()
                LoginMapper.setAppLoginInfo(loginResultRes.data)
            }
        } catch (e: Exception) {
            _loginResult.value = BiliResponse.Error(-1, e.message ?: "未知错误")
        }

    }
}
