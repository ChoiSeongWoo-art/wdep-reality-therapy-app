import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 고정 서명 키 정보. keystore.properties 는 내 컴퓨터에만 두고 저장소에는 올리지 않는다 (.gitignore)
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.sungwoo.wdep"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sungwoo.wdep"
        minSdk = 33
        targetSdk = 36
        versionCode = 22
        versionName = "6.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // keystore.properties 가 있으면 고정 키로, 없으면 이 컴퓨터의 디버그 키로 서명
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
    // 화면 캡처 테스트(ScreensTest)가 앱 리소스를 쓰도록
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

// 화면 캡처 테스트는 따로 돌린다 (릴리스 빌드의 테스트에서는 뺀다)
tasks.withType<Test>().configureEach {
    if (name.contains("Release")) exclude("**/ScreensTest*")
    // Robolectric 에서 화면을 그림으로 뜨려면 필요
    systemProperty("robolectric.pixelCopyRenderMode", "hardware")
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

kotlin {
    jvmToolchain(21)
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.health.connect:connect-client:1.1.0")
    // 구글 드라이브로 매일 기록 보내기 (구글 로그인 + 매일 아침 작업)
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    // 위치 기록 (배터리를 아끼는 큰 이동 감지)
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // 갤럭시 워치 앱과 주고받기
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    // 정령 3D (VRoid 에서 만든 VRM 파일을 그리기)
    implementation("com.google.android.filament:filament-android:1.56.0")
    implementation("com.google.android.filament:gltfio-android:1.56.0")
    implementation("com.google.android.filament:filament-utils-android:1.56.0")
    testImplementation("junit:junit:4.13.2")
    // 안드로이드의 org.json 은 단위 테스트에서 비어 있어서, 테스트에만 실제 라이브러리를 넣는다
    testImplementation("org.json:json:20240303")
    // 실제 화면을 PNG로 그려 보는 테스트 (앱에는 들어가지 않음)
    testImplementation(bom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.16")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
