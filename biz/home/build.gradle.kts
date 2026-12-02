plugins {
    id("compose-plugin")
    alias(libs.plugins.kotlinx.serialization)
}

kotlin {

    sourceSets {
        commonMain.dependencies {
            implementation(libs.material3.adaptive.navigation.suite)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(projects.biz.login)
            implementation(projects.biz.message)
            implementation(projects.biz.user)
            implementation(projects.biz.recvids)
        }
    }

}

