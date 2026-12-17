// Gesture Studio 訓練端末（Android）。頭の動きを登録・認識し、PC デモへのキーイベントとして送る（SPEC.md）。
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.saberahmilab.gesturestudio"
    compileSdk {
        version = release(libs.versions.compile.sdk.get().toInt()) { minorApiLevel = libs.versions.compile.minor.api.get().toInt() }
    }
    defaultConfig {
        applicationId = "dev.saberahmilab.gesturestudio"
        minSdk = libs.versions.min.sdk.get().toInt()
        targetSdk = libs.versions.target.sdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        // 結合テスト（PcServerIntegrationTest）用。未設定ならそのテストはスキップされる
        unitTests.all { test ->
            listOf("GS_IT_PORT", "GS_IT_TOKEN").forEach { k -> System.getenv(k)?.let { test.environment(k, it) } }
        }
    }
    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*.md")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":sabera-core"))
    implementation(project(":sabera-simulator"))
    implementation(project(":communication"))
    implementation(project(":design-system"))
    implementation(project(":sensor-fusion"))

    implementation(libs.sabera.sdk)
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coroutines.android)
    implementation(libs.okhttp)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.coroutines.test)
}
