import org.gradle.api.tasks.testing.Test

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    // google-services.json 을 읽어 Firebase 설정(리소스)을 만들어 주는 플러그인
    id("com.google.gms.google-services")
}

// Robolectric 은 받은 파일(android-all)을 user.home 아래에 둡니다.
// 일부 빌드 환경에서 JVM 의 user.home 이 비정상 값("?")이라 받을 자리를 못 찾는 경우가 있어,
// HOME 환경변수를 그대로 넘겨 줍니다(CI·일반 PC 에서는 둘이 같아 영향이 없습니다).
tasks.withType<Test>().configureEach {
    System.getenv("HOME")?.takeIf { it.isNotBlank() }?.let { systemProperty("user.home", it) }
    // 작은 빌드 컴퓨터에서도 스레드를 너무 많이 만들지 않게 합니다.
    maxParallelForks = 1
    jvmArgs("-XX:ActiveProcessorCount=1")
}

// 릴리스 서명: CI(GitHub Actions)가 secret 에서 풀어 놓은 키스토어 경로를
// SIGNING_KEY_FILE 로 넘겨 주면 그 열쇠로 서명하고, 없으면 debug 열쇠로 서명합니다.
val signingKeyFile: File? = System.getenv("SIGNING_KEY_FILE")
    ?.let { File(it) }
    ?.takeIf { it.isFile }
val hasSigningKey = signingKeyFile != null

android {
    namespace = "com.jinisoft.jinimemo"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.jinisoft.jinimemo"
        minSdk = 26
        targetSdk = 34
        versionCode = 8
        versionName = "1.1.6"

        // 내장 Gemini 키. 공개 저장소에 키 원문을 적지 않으려고, CI(GitHub Actions)가
        // secret(GEMINI_API_KEY)을 환경변수로 넘겨 줄 때만 빌드에 들어갑니다.
        // 넘겨 주지 않으면 빈 값이라, 설정에 넣은 사용자 키만 씁니다.
        buildConfigField(
            "String",
            "GEMINI_API_KEY",
            "\"${System.getenv("GEMINI_API_KEY").orEmpty().trim()}\"",
        )

        // google-services.json 의 웹 클라이언트 ID 가 없을 때 쓰는 대비값.
        // (google-services 플러그인이 default_web_client_id 리소스를 만들어 주면 그 값이 우선입니다)
        buildConfigField("String", "WEB_CLIENT_ID", "\"${project.findProperty("jiniMemoWebClientId") ?: ""}\"")

        // 폰에서 쓰는 CPU(arm)만 넣어 APK 를 가볍게 합니다. (x86 은 에뮬레이터 전용)
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        if (hasSigningKey) {
            create("release") {
                storeFile = signingKeyFile
                storePassword = System.getenv("SIGNING_STORE_PASS")
                keyAlias = System.getenv("SIGNING_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASS")
                storeType = if (signingKeyFile!!.name.endsWith(".jks")) "JKS" else "PKCS12"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasSigningKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        // Kotlin 1.9.24 와 짝이 맞는 Compose 컴파일러
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")

    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Firebase 인증(Google 로그인) — '누가 로그인했는지'만 확인합니다. 메모는 저장하지 않습니다.
    implementation(platform("com.google.firebase:firebase-bom:33.1.2"))
    implementation("com.google.firebase:firebase-auth")

    // 기기에 저장된 Google 계정으로 로그인 + 드라이브 접근 토큰 (Credential Manager / Google Identity)
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.android.gms:play-services-auth:21.2.0")

    // Google Drive REST v3 (appDataFolder) 호출
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Firebase/ML Kit Task 를 코루틴에서 await() 로 기다리기 위해 필요
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.0")

    // 손글씨 인식(ML Kit Digital Ink Recognition) — 한국어 모델은 처음 한 번만 내려받습니다.
    implementation("com.google.mlkit:digital-ink-recognition:18.1.0")

    // 사진 속 한국어 글자 인식 (모델은 Google Play 서비스가 필요할 때 내려받습니다)
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-korean:16.0.0")

    // 온디바이스 AI (MediaPipe LLM Inference). 모델 파일은 앱에 넣지 않고 설정에서 내려받습니다.
    // Gemma 4 모델은 같은 서명 키의 다른 지니 앱과 나눠 씁니다(content://…modelshare).
    implementation("com.google.mediapipe:tasks-genai:0.10.24")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    // 안드로이드 클래스(SharedPreferences·FileProvider 등)를 쓰는 부분을 컴퓨터에서 검사합니다.
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.5.0")
}
