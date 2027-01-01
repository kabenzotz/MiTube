plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    // kapt genera el código de Room. Usa la versión de Kotlin del proyecto,
    // así no hace falta fijar una versión de KSP aparte.
    id("org.jetbrains.kotlin.kapt")
}

android {
    namespace = "es.mitube.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "es.mitube.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 4
        versionName = "0.4.0"
        // La clave viene del secreto YOUTUBE_API_KEY de GitHub (o de la variable de entorno en local).
        buildConfigField("String", "YOUTUBE_API_KEY", "\"${System.getenv("YOUTUBE_API_KEY") ?: ""}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kapt {
    correctErrorTypes = true
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    // Chrome Custom Tabs: reproductor de YouTube en el motor de Chrome
    implementation("androidx.browser:browser:1.8.0")

    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")

    // ExoPlayer
    implementation("androidx.media3:media3-exoplayer:1.11.1")

    // Soporte para streaming HLS (.m3u8)
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")

    // Interfaz del reproductor
    implementation("androidx.media3:media3-ui:1.11.1")

    // Media3 Session (se usará en el punto de segundo plano)
    implementation("androidx.media3:media3-session:1.11.1")

    // Base de datos local: favoritos e historial
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    kapt("androidx.room:room-compiler:2.7.2")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
