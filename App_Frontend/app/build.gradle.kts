// 文件作用：Android app 模块构建脚本——声明插件、包名/SDK 版本、Java 版本、Compose 开关与全部依赖。
// 注意：namespace 与 applicationId 为 com.example.ble_app，与 AndroidManifest 中 ${applicationId}.fileprovider 关联。
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// android 配置块：compileSdk/targetSdk 36，minSdk 26（Android 8.0+，支持 java.time 与 FileProvider 等能力）。
android {
    namespace = "com.example.ble_app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.ble_app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

// 发布构建：当前不开启混淆压缩（isMinifyEnabled=false），仅引用默认与项目 proguard 规则文件。
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
// 源码兼容 Java 11，并开启 Compose 编译支持。
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

// 依赖：Compose（BOM 统一版本，含 Material3/UI）、Lifecycle、Activity Compose、Retrofit + Gson、ZXing（core 生成二维码、android-embedded 扫码）、JUnit/Espresso 测试库。
dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.gson)
    implementation(libs.zxing.core)
    implementation(libs.zxing.android.embedded)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}