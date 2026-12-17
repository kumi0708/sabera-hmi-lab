// Projection Director 調整端末（Android）。グラスの HUD に四角形の略図を出し、頂点の微調整・暗転・ロックを PC に送る（SPEC.md）。
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.saberahmilab.projectiondirector"
    compileSdk {
        version = release(libs.versions.compile.sdk.get().toInt()) { minorApiLevel = libs.versions.compile.minor.api.get().toInt() }
    }
    defaultConfig {
        applicationId = "dev.saberahmilab.projectiondirector"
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
            listOf("PD_IT_PORT", "PD_IT_TOKEN").forEach { k -> System.getenv(k)?.let { test.environment(k, it) } }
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
