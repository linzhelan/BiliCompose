package top.suzhelan.bili.biz.login

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import dev.datlag.kcef.KCEF
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

fun desktopDestroyed() {
    KCEF.disposeBlocking()
}

@Composable
fun KCEFInit() {
    var restartRequired by remember { mutableStateOf(false) }
    var initialized by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) {
                val archive = findBundledKcefArchive(System.getProperty("compose.application.resources.dir"))
                // Installed application resources may be read-only. Extract once into a writable,
                // versioned per-user directory; KCEF writes install.lock after successful extraction.
                val root = File(System.getProperty("user.home"), ".bilicompose/kcef")
                val install = File(root, archive?.name?.removeSuffix(".tar.gz") ?: "development")
                val cache = File(root, "cache")
                check(cache.isDirectory || cache.mkdirs()) { "无法创建浏览器缓存目录：$cache" }

                val source = archive?.let(::BundledKcefSource)
                try {
                    KCEF.init(builder = {
                        installDir(install)
                        if (source != null) {
                            download {
                                custom(LOCAL_KCEF_URL)
                                client(source.client)
                            }
                        }
                        progress {
                            onDownloading { progress ->
                                status = if (archive != null) {
                                    "正在读取内置浏览器组件：${progress.coerceIn(0F, 100F).toInt()}%"
                                } else {
                                    "正在下载开发环境浏览器组件：${progress.coerceIn(0F, 100F).toInt()}%"
                                }
                            }
                            onExtracting { status = "正在解包浏览器组件…" }
                            onInstall { status = "正在安装浏览器组件…" }
                            onInitializing { status = "正在初始化浏览器…" }
                        }
                        settings {
                            cachePath = cache.absolutePath
                            logFile = File(root, "debug.log").absolutePath
                        }
                    }, onError = {
                        it?.printStackTrace()
                        failure = it?.localizedMessage ?: "浏览器组件初始化失败"
                    }, onRestartRequired = {
                        restartRequired = true
                    })
                } finally {
                    source?.close()
                }
            }
            if (failure == null && !restartRequired) initialized = true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            error.printStackTrace()
            failure = error.localizedMessage ?: "浏览器组件初始化失败"
        }
    }

    if (!initialized && !dismissed && (status != null || failure != null || restartRequired)) {
        Window(
            onCloseRequest = {
                if (failure != null || restartRequired) dismissed = true
            },
            title = "浏览器组件",
        ) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when {
                        restartRequired -> "浏览器组件需要重启应用后才能使用。"
                        failure != null -> "浏览器组件初始化失败：$failure"
                        else -> status.orEmpty()
                    },
                )
            }
        }
    }
}
