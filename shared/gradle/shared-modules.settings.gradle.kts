// 各アプリの android/settings.gradle.kts から apply する。
// 共有モジュールをリポジトリ内の相対パスで include し、他アプリのビルドを要求しない。
val sharedRoot = File(rootDir, "../../shared").canonicalFile

fun includeShared(name: String, relativeDir: String) {
    include(":$name")
    project(":$name").projectDir = File(sharedRoot, relativeDir)
}

includeShared("sabera-core", "sabera-core/android")
includeShared("sabera-simulator", "sabera-simulator/android")
includeShared("sensor-fusion", "sensor-fusion/android")
includeShared("communication", "communication/android")
includeShared("design-system", "design-system/android")
