package top.suzhelan.bili.biz.login

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.util.cio.readChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.Closeable
import java.io.File

internal const val LOCAL_KCEF_URL = "https://kcef-bundle.invalid/runtime.tar.gz"

/**
 * Native distributions contain exactly one verified platform archive.
 * A missing resource in a packaged launch is an installation error, not permission to download.
 * When run directly from an IDE without Compose resources, retain KCEF's development fallback.
 */
internal fun findBundledKcefArchive(resourcesDir: String?): File? {
    if (resourcesDir.isNullOrBlank()) return null
    val directory = File(resourcesDir, "kcef-runtime")
    val archives = directory.listFiles { file ->
        file.isFile && file.name.startsWith("jbr_jcef-") && file.name.endsWith(".tar.gz")
    }.orEmpty()
    check(archives.size == 1 && archives.single().length() > 0) {
        "缺少桌面版内置浏览器组件，请重新安装应用，或通过 Gradle desktop run 启动。"
    }
    return archives.single()
}

/**
 * Supply KCEF's existing downloader/unpacker with a local byte stream. MockEngine is an in-process
 * transport, so there are no HTTP connections, open ports or network fallback. A dedicated IO job
 * lets Ktor consume a large archive without reading it all into memory and closes it on cancellation.
 */
internal class BundledKcefSource(archive: File) : Closeable {
    private val readerJob = SupervisorJob()
    val client = HttpClient(MockEngine) {
        engine {
            addHandler { request ->
                check(request.method == HttpMethod.Get && request.url.toString() == LOCAL_KCEF_URL) {
                    "Unexpected KCEF archive request: ${request.url}"
                }
                respond(
                    content = archive.readChannel(coroutineContext = Dispatchers.IO + readerJob),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentLength, archive.length().toString()),
                )
            }
        }
    }

    override fun close() {
        readerJob.cancel()
        client.close()
    }
}
