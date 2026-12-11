import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 폰 앱과 같은 고정 서명 키 (워치와 폰이 서로 데이터를 주고받으려면 패키지 이름과 서명이 같아야 함)
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.sungwoo.wdep.watch"
    compileSdk = 36

    defaultConfig {
        // 폰 앱과 같은 패키지 이름
        applicationId = "com.sungwoo.wdep"
        minSdk = 30
        targetSdk = 34
        versionCode = 13
        versionName = "2.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keyProps.isNotEmpty()) {
                signingConfigs.create("release") {
                    storeFile = rootProject.file(keyProps.getProperty("storeFile"))
                    storePassword = keyProps.getProperty("storePassword")
                    keyAlias = keyProps.getProperty("keyAlias")
                    keyPassword = keyProps.getProperty("keyPassword")
                }
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin {
    jvmToolchain(21)
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.wear.compose:compose-material:1.4.1")
    implementation("androidx.wear.compose:compose-foundation:1.4.1")
    // 폰과 주고받기 (Wearable Data Layer)
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    // 타일 (공부 시작·끝 버튼)
    implementation("androidx.wear.tiles:tiles:1.4.1")
    implementation("androidx.wear.protolayout:protolayout:1.2.1")
    implementation("androidx.wear.protolayout:protolayout-material:1.2.1")
    implementation("androidx.concurrent:concurrent-futures:1.2.0")
    // 음성 인식이 없을 때 워치 입력 화면(키보드·음성)
    implementation("androidx.wear:wear-input:1.1.0")
    testImplementation("junit:junit:4.13.2")
}
