plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.gms.google-services")
}

val aiEnvironment = rootProject.file(".env").takeIf { it.isFile }?.readLines()
    ?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("#") }
    ?.associate { line ->
        require('=' in line) { "Expected KEY=value in .env" }
        val (key, value) = line.split('=', limit = 2)
        key.trim() to value.trim().removeSurrounding("\"").removeSurrounding("'")
    }.orEmpty()
fun aiValue(key: String, default: String = ""): String =
    providers.environmentVariable(key).orNull ?: aiEnvironment[key] ?: default
fun javaString(value: String) = "\"" + value.replace("\\", "\\\\")
    .replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\""

android {
    namespace = "app.walkthrough"
    compileSdk = 35
    ndkVersion = "28.2.13676358"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    defaultConfig {
        applicationId = "app.walkthrough"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        buildConfigField("String", "AI_BASE_URL", javaString(aiValue("AI_BASE_URL", "https://generativelanguage.googleapis.com/v1beta/openai/")))
        buildConfigField("String", "AI_MODEL", javaString(aiValue("AI_MODEL", "gemini-3.8-flash")))
        buildConfigField("String", "AI_API_KEY", javaString(aiValue("AI_API_KEY")))
        buildConfigField("boolean", "AI_CLOUD_ENABLED", aiValue("AI_CLOUD_ENABLED", aiValue("AI_API_KEY").isNotBlank().toString()).also {
            require(it == "true" || it == "false") { "AI_CLOUD_ENABLED must be true or false" }
        })
        buildConfigField("String", "AI_RESPONSE_FORMAT", javaString(aiValue("AI_RESPONSE_FORMAT", "json_object")))
        buildConfigField("String", "AI_TOKEN_PARAMETER", javaString(aiValue("AI_TOKEN_PARAMETER", "max_tokens")))
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                arguments += listOf("-DANDROID_STL=c++_shared", "-DCMAKE_BUILD_TYPE=Release")
                targets += "walkthrough_llama"
            }
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Compose BOM
    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3:1.5.0-alpha17") // Material 3 Expressive
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Firebase BoM
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // App Check — debug provider only here; registered only in debug builds
    debugImplementation("com.google.firebase:firebase-appcheck-debug:20.1.0")
    releaseImplementation("com.google.firebase:firebase-appcheck-playintegrity")

    // Local data
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // EXIF orientation for camera JPEGs (GPS never read from EXIF)
    implementation("androidx.exifinterface:exifinterface:1.4.1")

    // Coil — only extra UI dependency (local thumbnails)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Tests
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
