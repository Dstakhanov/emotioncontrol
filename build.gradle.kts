import com.android.build.api.dsl.CommonExtension

buildscript {
    dependencies {
        // AGP 9 компилирует Kotlin сам; здесь задаётся версия компилятора.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}

// Общие настройки всех Android-модулей.
subprojects {
    plugins.withId("com.android.base") {
        extensions.configure<CommonExtension> {
            compileSdk {
                version = release(rootProject.libs.versions.compileSdk.get().toInt()) {
                    minorApiLevel = rootProject.libs.versions.compileSdkMinor.get().toInt()
                }
            }
            defaultConfig.minSdk = rootProject.libs.versions.minSdk.get().toInt()
            compileOptions.sourceCompatibility = JavaVersion.VERSION_17
            compileOptions.targetCompatibility = JavaVersion.VERSION_17
            testOptions.unitTests.isIncludeAndroidResources = true
        }
    }
    tasks.withType<Test>().configureEach {
        maxHeapSize = "2g"
        testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
}
