import com.android.build.api.dsl.CompileSdkSpec
import org.gradle.api.JavaVersion
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*＊ 
 * 构建配置
 ＊*/
object BuildVersionConfig {

    const val APPLICATION_ID = "top.suzhelan.bili"
    val JVM_TARGET = JvmTarget.JVM_17
    val JAVA_VERSION = JavaVersion.VERSION_17
    const val KOTLIN = "17"
    val COMPILE_SDK: CompileSdkSpec.() -> Unit = {
        version = release(37) { minorApiLevel = 2 }
    }
    const val TARGET_SDK = 37
    const val MIN_SDK = 26
    const val ENABLE_IOS = true
}
