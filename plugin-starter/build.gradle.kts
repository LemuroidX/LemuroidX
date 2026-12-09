plugins {
    id("com.android.application")
    id("kotlin-android")
}
android {
    namespace = "io.github.johnvondrashek.gameinfo"
    defaultConfig {
        applicationId = "io.github.johnvondrashek.gameinfo"
        versionCode = 2
        versionName = "1.1"
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation(project(":plugin-api")) }
