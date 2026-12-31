import org.jetbrains.kotlin.compose.compiler.gradle.ComposeFeatureFlag

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "ru.akimov.podhod"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.akimov.podhod"
        minSdk = 26
        targetSdk = 35
        versionCode = 15
        versionName = "7.5"
    }
    signingConfigs {
        // The key comes from environment variables in GitHub Actions, otherwise the debug one is used
        create("release") {
            System.getenv("VYSHKA_KEYSTORE")?.let {
                storeFile = file(it)
                storePassword = System.getenv("VYSHKA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("VYSHKA_KEY_ALIAS")
                keyPassword = System.getenv("VYSHKA_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            val own = signingConfigs.getByName("release")
            signingConfig = if (own.storeFile != null) own else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint { checkReleaseBuilds = false }
    buildFeatures {
        compose = true
    }
}

composeCompiler {
    // The simulation lives in plain objects, the screen is redrawn by a frame counter
    featureFlags.add(ComposeFeatureFlag.StrongSkipping.disabled())
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit:2.0.21")
    testImplementation("junit:junit:4.13.2")
}
