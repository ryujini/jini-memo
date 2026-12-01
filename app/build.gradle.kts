plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    // google-services.json 을 읽어 Firebase 설정(리소스)을 만들어 주는 플러그인
    id("com.google.gms.google-services")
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
        versionCode = 4
        versionName = "1.1.2"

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

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric 이 임시 파일·의존성 jar 를 쓸 수 있는 확실한 위치를 지정합니다.
            val tmp = layout.buildDirectory.dir("test-tmp").get().asFile.apply { mkdirs() }
            it.systemProperty("java.io.tmpdir", tmp.absolutePath)
            it.systemProperty("user.home", tmp.absolutePath)
            // 테스트 JVM 이 쓰는 스레드·메모리를 묶어 둡니다(작은 러너에서도 안정적).
            it.maxHeapSize = "1536m"
            it.maxParallelForks = 1
            it.jvmArgs("-XX:ActiveProcessorCount=1", "-XX:MaxMetaspaceSize=512m", "-Xss768k")
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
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
    // 모델 저장소·공유 provider·설정을 실제 안드로이드 클래스로 확인하는 단위 테스트
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core-ktx:1.5.0")
}
