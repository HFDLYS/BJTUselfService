import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.0"
    id("kotlin-kapt")
    id("com.google.dagger.hilt.android")
}

val classroomLocal = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val classroomToken = providers.environmentVariable("BJTUFREEC_APP_TOKEN").orNull
    ?: classroomLocal.getProperty("BJTUFREEC_APP_TOKEN", "")
require(classroomToken.isBlank() || Regex("[A-Za-z0-9_-]{43,512}").matches(classroomToken)) {
    "BJTUFREEC_APP_TOKEN must be a URL-safe random capability token"
}
fun buildConfigString(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""


android {
    namespace = "team.bjtuss.bjtuselfservice"
    compileSdk = 35

    defaultConfig {
        applicationId = "team.bjtuss.bjtuselfservice"
        minSdk = 28
        targetSdk = 34
        versionCode = 12
        versionName = "v1.9.0"

        buildConfigField("String", "FREEC_API_BASE_URL", buildConfigString("https://cdn13.koimune.com/"))
        buildConfigField("String", "FREEC_APP_TOKEN", buildConfigString(classroomToken))
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }

    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
        }
    }
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst { check(classroomToken.isNotBlank()) { "Set BJTUFREEC_APP_TOKEN in Actions Secrets or ignored local.properties before releasing" } }
}

dependencies {
    val media3 = "1.8.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.6.1")

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.common)
    testImplementation(libs.junit)
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.bouncycastle:bcprov-jdk18on:1.86")
    implementation("org.jsoup:jsoup:1.14.3")
    implementation("com.github.jeziellago:compose-markdown:0.5.6")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.google.dagger:hilt-android:2.51.1")
    kapt("com.google.dagger:hilt-android-compiler:2.51.1")
    implementation("io.github.oleksandrbalan:lazytable:1.8.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    implementation("org.jetbrains.kotlin:kotlin-reflect:1.8.0")
    implementation("com.google.code.gson:gson:2.11.0")

    implementation("com.squareup.moshi:moshi-kotlin:1.13.0")
    implementation("com.kizitonwose.calendar:compose:2.6.0")
    implementation ("com.google.accompanist:accompanist-swiperefresh:0.30.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-core:1.6.2") // 核心库
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2") // JSON 支持
    implementation ("com.airbnb.android:lottie-compose:4.0.0")
    implementation("com.github.yalantis:ucrop:2.2.8")
    implementation("dev.chrisbanes.haze:haze:0.7.1")
    
    // Jetpack Glance for Widgets
    implementation("androidx.glance:glance-appwidget:1.1.0")
    implementation("androidx.glance:glance-material3:1.1.0")
}
kapt {
    correctErrorTypes = true
}
