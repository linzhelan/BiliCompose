import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    kotlin("jvm")
}

apply(from = "kcef-packaging.gradle.kts")

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(projects.bili) {
        // Mediamp declares these test dependencies on its production runtime variant.
        exclude(group = "org.jetbrains.compose.ui", module = "ui-test")
        exclude(group = "org.jetbrains.compose.ui", module = "ui-test-junit4")
        if (System.getProperty("os.name").startsWith("Windows")) {
            exclude(group = "org.jetbrains.compose.desktop", module = "desktop-jvm-macos-arm64")
        }
    }
}

kotlin {
    jvmToolchain(BuildVersionConfig.KOTLIN.toInt())
}

compose.desktop {
    application {
        mainClass = "top.suzhelan.bili.MainKt"
        // KCEF also needs these opens in the packaged launcher, not just Gradle run.
        jvmArgs("--add-opens=java.desktop/sun.awt=ALL-UNNAMED", "--add-opens=java.desktop/java.awt.peer=ALL-UNNAMED")
        if (System.getProperty("os.name").contains("Mac")) {
            jvmArgs("--add-opens=java.desktop/sun.lwawt=ALL-UNNAMED", "--add-opens=java.desktop/sun.lwawt.macosx=ALL-UNNAMED")
        }
        // Desktop libraries can target Java 25 when built by the Gradle daemon.
        javaHome = javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(25))
        }.get().metadata.installationPath.asFile.absolutePath

        nativeDistributions {

            appResourcesRootDir.set(file("appResources"))
            modules("jdk.unsupported") // VLCJ uses sun.misc.Unsafe for video frame buffers.

            targetFormats(TargetFormat.Dmg, TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "BiliCompose"
            packageVersion = "1.0.0"
            description = "description"
            copyright = "© 2025 suzhelan. All rights reserved."
            vendor = "Suzhelan"
//            licenseFile.set(project.file("LICENSE.txt"))
            windows {
                shortcut = true
                perUserInstall = true
                iconFile.set(project.file("icons/icon.ico"))
                //设置编译结果路径
                outputBaseDir.set(project.file("windows"))
            }
        }


        buildTypes.release.proguard {
            // Keep the original bytecode while optional desktop dependencies prevent preverification.
            isEnabled.set(false)
            version = "7.10.0"
            optimize.set(true)
            obfuscate.set(false)
            this.configurationFiles.from(file("proguard-desktop.pro"))
        }

    }
}
