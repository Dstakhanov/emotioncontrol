plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Параметры сборки приходят из CI через переменные окружения.
val buildNumber = providers.environmentVariable("VERSION_CODE").orNull?.toIntOrNull() ?: 1
val keystorePath = providers.environmentVariable("KEYSTORE_FILE").orNull

android {
    namespace = "ru.emotioncontrol"

    defaultConfig {
        applicationId = "ru.emotioncontrol"
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = providers.environmentVariable("KEYSTORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    lint { checkDependencies = true }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":feature-emotions"))
    implementation(project(":widget"))
    implementation(project(":feature-regulation"))
    implementation(project(":feature-empathy"))
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.glance.appwidget)
    debugImplementation(libs.compose.ui.test.manifest)
}
