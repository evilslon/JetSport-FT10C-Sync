
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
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

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    defaultConfig {
        applicationId = "org.ft10csync.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 172
        versionName = "1.1.0"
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
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    testImplementation("junit:junit:4.13.2")
}
