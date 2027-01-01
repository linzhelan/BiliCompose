package top.suzhelan.bili.biz.login.js

import com.multiplatform.webview.jsbridge.IJsMessageHandler
import com.multiplatform.webview.jsbridge.JsMessage
import com.multiplatform.webview.web.WebViewNavigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import top.suzhelan.bili.biz.login.model.VerifyResult

// 回调在当前 WebView 的 Compose 生命周期内处理，销毁时不再处理旧消息。
class StatusJsMessageHandler(
    private val scope: CoroutineScope,
    private val verifyCallback: (VerifyResult) -> Unit
) : IJsMessageHandler {
    private val json = Json { ignoreUnknownKeys = true }

    override fun handle(
        message: JsMessage,
        navigator: WebViewNavigator?,
        callback: (String) -> Unit
    ) {
        scope.launch {
            val result = runCatching {
                json.decodeFromString(VerifyResult.serializer(), message.params)
            }.getOrElse {
                VerifyResult(null, "error", 0)
            }
            runCatching { callback("ComposeResult:OK") }
            verifyCallback(result)
        }
    }

    override fun methodName() = "onStatus"
}
