import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/*
 * Release-Signatur (siehe docs/SIGNATUR.md). Gradle signiert nur, wenn Schlüsseldatei UND Passwort bekannt sind
 * (Umgebungsvariablen in GitHub Actions). Lokal steht in keystore.properties nur der Pfad: Dann entsteht eine
 * unsignierte Release-APK, und scripts/release-lokal.sh signiert sie mit Passwortabfrage.
 * Debug-Builds sind davon nicht betroffen.
 */
val keystoreProperties = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}

fun signingValue(property: String, env: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProperties.getProperty(property)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingValue("storeFile", "BLECHAKTE_KEYSTORE_FILE")
val releaseStorePassword = signingValue("storePassword", "BLECHAKTE_KEYSTORE_PASSWORD")

android {
    namespace = "de.blechakte"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.blechakte"
        minSdk = 29
        targetSdk = 36
        versionCode = 11
        // Gleich dem Tag ohne „v“, samt Zusatz: Daran erkennt die App, ob sie selbst eine Vorabversion ist.
        versionName = "0.9.0-beta"
        // Nur ARM (alle üblichen Handys). Die Texterkennung bringt je Architektur rund 10 MB mit;
        // ohne x86/x86_64 ist die App etwa 23 MB kleiner. Für einen x86-Emulator die Zeile vorübergehend entfernen.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        if (releaseStoreFile != null && releaseStorePassword != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = signingValue("keyAlias", "BLECHAKTE_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "BLECHAKTE_KEY_PASSWORD")
                // v3 erlaubt später einen geordneten Schlüsseltausch (Rotation), ohne dass Nutzer neu installieren müssen.
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            // Optional: eigener Maven-Spiegel für Robolectric-Laufzeitdateien (z. B. in ~/.gradle/gradle.properties).
            providers.gradleProperty("robolectricRepositoryUrl").orNull?.let {
                test.systemProperty("robolectric.dependency.repo.url", it)
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.play.services.location)
    implementation(libs.androidx.work.runtime)
    // Texterkennung läuft auf dem Gerät; das Modell steckt in der App (kein Nachladen, kein Netz nötig).
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.document.scanner)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
