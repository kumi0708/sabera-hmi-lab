// sensor-fusion: IMU の単位・時刻・バイアス補正・姿勢・リセンター・頭部ジェスチャー FSM。
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.saberahmilab.fusion"
    compileSdk {
        version = release(libs.versions.compile.sdk.get().toInt()) { minorApiLevel = libs.versions.compile.minor.api.get().toInt() }
    }
    defaultConfig {
        minSdk = libs.versions.min.sdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(project(":sabera-core"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.coroutines.test)
}
