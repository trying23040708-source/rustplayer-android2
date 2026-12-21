plugins {
    id("com.android.application") version "8.5.2"
    id("org.jetbrains.kotlin.android") version "1.9.24"
}
android {
    namespace = "app.rustplayer"
    compileSdk = 34
    defaultConfig { applicationId = "app.rustplayer"; minSdk = 26; targetSdk = 34; versionCode = 1; versionName = "1.0" }
    // Debug key so the release APK installs directly. Use your own key to publish.
    buildTypes { release { signingConfig = signingConfigs.getByName("debug") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
