import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose.compiler)
    alias(libs.plugins.compose)
    alias(libs.plugins.paparazzi)
    alias(libs.plugins.protobuf)
    alias(libs.plugins.koin.compiler)
}

val localProperties = Properties().also { properties ->
    val propertiesFile = rootDir.resolve("local.properties")
    if (propertiesFile.exists()) {
        propertiesFile.inputStream().use(properties::load)
    }
}

android {
    namespace = "net.matsudamper.kmp.activitypub.android"
    compileSdk {
        version = release(libs.versions.androidCompileSdk.get().toInt()) {
            minorApiLevel = libs.versions.androidCompileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "net.matsudamper.kmp.activitypub"
        minSdk = 29
        targetSdk = libs.versions.androidCompileSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
        // PR の CI で配る APK を小さくするため、入れる ABI を外から絞れるようにする
        val ciAbiFilter = System.getenv("CI_ABI_FILTER")?.takeIf { it.isNotBlank() }
        if (ciAbiFilter != null) {
            ndk {
                abiFilters += ciAbiFilter.split(",").map { it.trim() }
            }
        }
    }

    signingConfigs {
        val debugKeystorePath = System.getenv("DEBUG_KEYSTORE_PATH") ?: localProperties["DEBUG_KEYSTORE_PATH"] as? String
        if (debugKeystorePath != null) {
            create("sharedDebug") {
                storeFile = file(debugKeystorePath)
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        named("debug") {
            signingConfig = signingConfigs.findByName("sharedDebug") ?: signingConfigs.getByName("debug")
        }
        // ストア配布はしないので、インストール済みの Debug ビルドと同じ鍵で署名する
        named("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("sharedDebug") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        val isPaparazziRequested =
            gradle.startParameter.taskNames.any { taskName ->
                taskName.contains("Paparazzi", ignoreCase = true)
            }
        unitTests.all { test ->
            test.javaLauncher.set(
                javaToolchains.launcherFor {
                    languageVersion.set(JavaLanguageVersion.of(25))
                },
            )
            test.useJUnit {
                if (isPaparazziRequested) {
                    includeCategories("net.matsudamper.kmp.activitypub.android.PaparazziTestCategory")
                } else {
                    excludeCategories("net.matsudamper.kmp.activitypub.android.PaparazziTestCategory")
                }
            }
        }
    }
}

protobuf {
    protoc {
        artifact = libs.protobuf.protoc.get().toString()
    }
    generateProtoTasks {
        all().configureEach {
            builtins {
                create("java") {
                    option("lite")
                }
            }
        }
    }
}

dependencies {
    implementation(project(":frontend:api"))
    implementation(project(":frontend:navigation"))
    implementation(project(":frontend:feature:home"))

    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.browser)
    implementation(libs.protobuf.javalite)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.play.services.auth.blockstore)
    implementation(libs.mlkit.translate)
    implementation(libs.androidx.credentials)
    // Android 13 以前は Google Play 開発者サービス経由でパスキーを扱う
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.koin.android)
    implementation(libs.koin.annotations)
    implementation(libs.koin.compose)
    implementation(libs.koin.compose.viewmodel)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(libs.paparazzi)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.composable.preview.scanner.android)
}
