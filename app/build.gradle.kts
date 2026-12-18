
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val signingPropertiesFile =
    providers.environmentVariable("JETSPORT_SIGNING_PROPERTIES")
        .orNull
        ?.let { file(it) }
        ?: file("keystore.properties")

val signingProperties = Properties()

if (signingPropertiesFile.isFile) {
    signingPropertiesFile.inputStream().use {
        signingProperties.load(it)
    }
}

val requiredSigningProperties = listOf(
    "storeFile",
    "storePassword",
    "keyAlias",
    "keyPassword"
)

val releaseSigningConfigured =
    signingPropertiesFile.isFile &&
        requiredSigningProperties.all {
            !signingProperties.getProperty(it).isNullOrBlank()
        }

fun signingProperty(name: String): String =
    signingProperties.getProperty(name)?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: throw GradleException(
            "Missing or empty '$name' in release signing properties."
        )

android {
    namespace = "org.ft10csync.app"
    compileSdk = 35

    buildFeatures {
        buildConfig = true
        compose = true
    }

    defaultConfig {
        applicationId = "org.ft10csync.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 173
        versionName = "1.2.0"
    }

    if (releaseSigningConfigured) {
        signingConfigs {
            create("release") {
                storeFile = file(signingProperty("storeFile"))
                storePassword = signingProperty("storePassword")
                keyAlias = signingProperty("keyAlias")
                keyPassword = signingProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// Require the permanent signing key before packaging Release APK/AAB.
tasks.configureEach {
    if (name == "packageRelease" || name == "bundleRelease") {
        doFirst {
            if (!signingPropertiesFile.isFile) {
                throw GradleException(
                    "Release signing configuration not found: $signingPropertiesFile"
                )
            }

            if (!releaseSigningConfigured) {
                throw GradleException(
                    "Release signing properties are incomplete. " +
                        "Required: storeFile, storePassword, keyAlias, keyPassword."
                )
            }

            val keystoreFile = file(signingProperty("storeFile"))

            if (!keystoreFile.isFile) {
                throw GradleException(
                    "Release keystore file does not exist: $keystoreFile"
                )
            }
        }
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation(platform("androidx.compose:compose-bom:2024.10.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
}
