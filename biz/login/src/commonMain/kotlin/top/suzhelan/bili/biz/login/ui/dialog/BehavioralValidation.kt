package top.suzhelan.bili.biz.login.ui.dialog

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import bilicompose.biz.login.generated.resources.Res
import bilicompose.biz.login.generated.resources.verify_cancel
import com.multiplatform.webview.jsbridge.rememberWebViewJsBridge
import com.multiplatform.webview.web.LoadingState
import com.multiplatform.webview.web.WebView
import com.multiplatform.webview.web.rememberWebViewNavigator
import com.multiplatform.webview.web.rememberWebViewStateWithHTMLData
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.stringResource
import top.suzhelan.bili.api.BiliResponse
import top.suzhelan.bili.biz.login.js.StatusJsMessageHandler
import top.suzhelan.bili.biz.login.model.Captcha
import top.suzhelan.bili.biz.login.model.VerifyResult
import top.suzhelan.bili.biz.login.viewmodel.BehavioralViewModel

/** 进行行为验证的 Dialog。未就绪时也允许用户取消。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BehavioralValidationDialog(
    geetest: BiliResponse<Captcha>,
    verifyCallback: (VerifyResult) -> Unit,
    visible: Boolean,
    onDismiss: () -> Unit
) {
    if (!visible) return
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .padding(20.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.5f)
        ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                BehavioralValidation(geetest, verifyCallback)
            }
            TextButton(
                modifier = Modifier.align(Alignment.End).padding(horizontal = 8.dp),
                onClick = onDismiss
            ) {
                Text(stringResource(Res.string.verify_cancel))
            }
        }
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
fun BehavioralValidation(
    response: BiliResponse<Captcha>,
    verifyCallback: (VerifyResult) -> Unit,
    vm: BehavioralViewModel = viewModel { BehavioralViewModel() },
) {
    val currentCallback by rememberUpdatedState(verifyCallback)
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (!ready) {
            // 桌面 WebView 可能尚未初始化成功，不能无限等待，也不能触发短信发送。
            delay(60_000)
            currentCallback(VerifyResult(null, "error", 0))
        }
    }
    LaunchedEffect(Unit) {
        vm.loadHtmlData()
    }
    val htmlDataState by vm.htmlData.collectAsStateWithLifecycle()
    val captcha = (response as? BiliResponse.Success)?.data
    if (captcha == null || htmlDataState.length <= 64) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    // 仅在真正的 HTML 和 captcha 参数均已完成载入时创建 WebView。
    val webViewState = rememberWebViewStateWithHTMLData(htmlDataState)
    val navigator = rememberWebViewNavigator()
    val jsBridge = rememberWebViewJsBridge()
    val scope = rememberCoroutineScope()
    DisposableEffect(jsBridge) {
        val handler = StatusJsMessageHandler(scope) { result ->
            if (result.eventType == "ready") ready = true
            currentCallback(result)
        }
        jsBridge.register(handler)
        onDispose { jsBridge.unregister(handler) }
    }

    var started by remember { mutableStateOf(false) }
    LaunchedEffect(webViewState.loadingState, webViewState.pageTitle) {
        // Desktop 首次会载入空白页。仅当实际验证页完成载入后才初始化极验。
        if (!started && webViewState.loadingState is LoadingState.Finished &&
            webViewState.pageTitle == "极验验证") {
            started = true
            val gt = JsonPrimitive(captcha.geetest.gt).toString()
            val challenge = JsonPrimitive(captcha.geetest.challenge).toString()
            navigator.evaluateJavaScript("startVerify($gt,$challenge)")
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!ready) CircularProgressIndicator()
        WebView(
            navigator = navigator,
            webViewJsBridge = jsBridge,
            state = webViewState,
            modifier = Modifier.fillMaxSize()
        )
    }
}
