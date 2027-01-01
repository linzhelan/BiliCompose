package top.suzhelan.bili.biz.login

import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.core.readBytes
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class KcefBundleTest {
    @Test
    fun packagedArchiveIsRequiredButDirectIdeLaunchCanFallback() {
        val directory = Files.createTempDirectory("kcef-resources").toFile()
        try {
            assertNull(findBundledKcefArchive(null))
            assertFailsWith<IllegalStateException> { findBundledKcefArchive(directory.path) }
            val resources = directory.resolve("kcef-runtime").apply { mkdirs() }
            val archive = resources.resolve("jbr_jcef-21.0.13.1-linux-x64-b1163.136.tar.gz")
                .apply { writeBytes(byteArrayOf(1)) }
            assertEquals(archive, findBundledKcefArchive(directory.path))
            resources.resolve("jbr_jcef-other.tar.gz").writeBytes(byteArrayOf(2))
            assertFailsWith<IllegalStateException> { findBundledKcefArchive(directory.path) }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun suppliesLargeArchiveWithoutNetwork() = runBlocking {
        val archive = Files.createTempFile("kcef-bundle", ".tar.gz").toFile()
        val bytes = ByteArray(256 * 1024) { (it % 251).toByte() }
        try {
            archive.writeBytes(bytes)
            BundledKcefSource(archive).use { source ->
                source.client.prepareGet(LOCAL_KCEF_URL).execute { response ->
                    assertEquals(bytes.size.toString(), response.headers[HttpHeaders.ContentLength])
                    assertContentEquals(bytes, response.bodyAsChannel().readRemaining().readBytes())
                }
            }
        } finally {
            archive.delete()
        }
    }
}
