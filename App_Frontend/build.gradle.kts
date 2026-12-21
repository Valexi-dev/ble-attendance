// Top-level build file where you can add configuration options common to all sub-projects/modules.
// 文件作用：Android 工程根构建脚本，仅声明插件版本别名并 apply false（由 app 模块实际应用）；版本号集中在 gradle/libs.versions.toml。
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}