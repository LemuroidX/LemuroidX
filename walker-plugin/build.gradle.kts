plugins {
    id("com.android.application")
    id("kotlin-android")
    id("kotlinx-serialization")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "io.github.johnvondrashek.gen1walker"
    defaultConfig {
        applicationId = "io.github.johnvondrashek.gen1walker"
        versionCode = 2
        versionName = "1.1"
    }
    buildFeatures { compose = true }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(project(":plugin-api"))
    implementation(deps.libs.kotlin.serializationJson)
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.activity:activity-ktx:1.8.2")
    implementation(platform(deps.libs.androidx.compose.composeBom))
    implementation("androidx.compose.material3:material3:1.3.2")
    implementation("androidx.compose.foundation:foundation:1.8.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.6")
    implementation("androidx.compose.material:material-ripple:1.8.2")
    testImplementation("junit:junit:4.13.2")
}
