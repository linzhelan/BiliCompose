import org.gradle.api.tasks.Sync
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale

// Keep the release and all published SHA-512 checksums together when updating JCEF.
// Matches the JBR package selected by KCEF at the time this release was introduced:
// https://github.com/JetBrains/JetBrainsRuntime/releases/tag/jbr-release-21.0.13.1b1163.136
val jbrVersion = "21.0.13.1"
val jbrBuild = "1163.136"
val jbrChecksums = mapOf(
    "linux-x64" to "fbaed3ec542e6dc92655cd5e4b06c65702e0d2837c97713ca6f708aae40ed8f49e4d46530dc67d960529ead83d8f6327fde2650011573ce4fe02e19c42b31ab8",
    "linux-aarch64" to "53e1f877ee1d71dba83172b564f10568c0986485c19bea6c09eb209bce13ad2b3f015663e9a3ffb4c65d77f252bf6da11196f09d6903f367c1815c8c889cdb22",
    "osx-x64" to "0fd7b0f28e4ec1f2f8206393c81dbffe747cace06b4a55bc35626ee14ebfbf4b29388b322bd252e1e75da3414bc943f2fd6b7032c696c6d61cddf9afcc6fed9d",
    "osx-aarch64" to "f91c4112be74eac3e7c7b52967106525e7ef20cc0799159026c7f8c8a49ff688e4a01345f5c957cf186c185efcdfb78fd730dc00e8098c06e4db0b9e5d64420d",
    "windows-x64" to "37a95cfc5eae121d65bfeac51accf77170ee81ead4c38de79b2727ed27462beeb10859857ee3deac27ef9070927dc71f90026e15247b43c567fca6ace5b4b209",
    "windows-aarch64" to "2a9a012d688df7cf44fc7b4aca37844f971135cb32141fdf8f2985d35f2b7a91d8a27badcb07fe68a2ca629fdb6168e222b260a3f1573997c43acfab73147ac0",
)

// Compose native installers are built on their target OS/architecture.
val jbrPlatform = providers.provider {
    val osName = System.getProperty("os.name").lowercase(Locale.ROOT)
    val os = when {
        osName.startsWith("windows") -> "windows"
        osName.startsWith("mac") || osName.startsWith("darwin") -> "osx"
        osName.startsWith("linux") -> "linux"
        else -> error("Unsupported KCEF OS: $osName")
    }
    val arch = when (val archName = System.getProperty("os.arch").lowercase(Locale.ROOT)) {
        "amd64", "x86_64", "x64" -> "x64"
        "aarch64", "arm64" -> "aarch64"
        else -> error("Unsupported KCEF architecture: $archName")
    }
    "$os-$arch"
}
val jbrArchiveName = jbrPlatform.map { "jbr_jcef-$jbrVersion-$it-b$jbrBuild.tar.gz" }
val jbrArchive = layout.buildDirectory.file(jbrArchiveName.map { "kcef/$it" })
val manualArchive = providers.gradleProperty("kcefArchive").orNull?.let { rootProject.file(it) }
val offline = gradle.startParameter.isOffline

fun sha512(file: File): String {
    val digest = MessageDigest.getInstance("SHA-512")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(128 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

val prepareKcefArchive = tasks.register("prepareKcefArchive") {
    group = "distribution"
    description = "Download and verify the native JCEF archive for this desktop package"
    inputs.property("archiveName", jbrArchiveName)
    inputs.property("sha512", jbrPlatform.map { jbrChecksums.getValue(it) })
    if (manualArchive != null) inputs.file(manualArchive)
    outputs.file(jbrArchive)

    doLast {
        val expected = jbrChecksums.getValue(jbrPlatform.get())
        val target = jbrArchive.get().asFile
        if (target.isFile && sha512(target) == expected) return@doLast

        target.parentFile.mkdirs()
        val part = File(target.parentFile, "${target.name}.part")
        val url = "https://cache-redirector.jetbrains.com/intellij-jbr/${target.name}"
        try {
            if (manualArchive != null) {
                check(manualArchive.isFile) { "Missing KCEF archive: $manualArchive" }
                check(sha512(manualArchive) == expected) { "Invalid SHA-512 for $manualArchive; expected $expected" }
                manualArchive.copyTo(part, overwrite = true)
            } else {
                check(!offline) {
                    "KCEF archive not cached. Build online or pass -PkcefArchive=/path/to/${target.name}"
                }
                var failure: Exception? = null
                for (attempt in 1..3) {
                    try {
                        val connection = URI(url).toURL().openConnection() as HttpURLConnection
                        try {
                            connection.connectTimeout = 30_000
                            connection.readTimeout = 120_000
                            connection.instanceFollowRedirects = true
                            check(connection.responseCode == 200) { "HTTP ${connection.responseCode}: $url" }
                            connection.inputStream.buffered().use { input ->
                                part.outputStream().buffered().use { output -> input.copyTo(output) }
                            }
                        } finally {
                            connection.disconnect()
                        }
                        check(sha512(part) == expected) { "SHA-512 mismatch: $url" }
                        failure = null
                        break
                    } catch (error: Exception) {
                        failure = error
                        part.delete()
                        logger.warn("KCEF archive download attempt $attempt/3 failed: ${error.message}")
                        if (attempt < 3) Thread.sleep(attempt * 2000L)
                    }
                }
                if (failure != null) throw GradleException("Could not prepare KCEF; use -PkcefArchive=/path/to/${target.name}", failure)
            }
            check(sha512(part) == expected) { "KCEF archive checksum mismatch" }
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            part.delete()
        }
    }
}

// Compose copies this task's output into all native app images (and Gradle run).
// Keep the original appResources directories, e.g. VLC, unchanged.
tasks.withType<Sync>().configureEach {
    if (name == "prepareAppResources") {
        dependsOn(prepareKcefArchive)
        from(jbrArchive) { into("kcef-runtime") }
    }
}
