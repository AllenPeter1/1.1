import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Release signing comes from keystore.properties on your computer (never commit it), or from
// environment variables set by the GitHub "Build Play bundle" workflow from repository secrets.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) keystorePropertiesFile.inputStream().use { load(it) }
}
fun signingValue(propertyKey: String, envKey: String): String? =
    System.getenv(envKey)?.takeIf { it.isNotBlank() } ?: keystoreProperties.getProperty(propertyKey)

val releaseStoreFile = signingValue("storeFile", "SIGNING_STORE_FILE")
val hasReleaseSigning = releaseStoreFile != null && rootProject.file(releaseStoreFile).exists()

android {
    // applicationId is the permanent Play Store ID; it can never change after the first upload.
    namespace = "com.allenpeter.dailytracker"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.allenpeter.daysum"
        minSdk = 26
        targetSdk = 36
        // Every Play upload needs a higher versionCode; the GitHub workflow passes its run number.
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = "3.12.7"

        // The built-in voice ships native code for real phones only (not emulators' x86).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = signingValue("storePassword", "SIGNING_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SIGNING_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        // Report problems but never block the Play build over a lint warning.
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        // Only the JNI bridge + onnxruntime are used by the built-in voice.
        jniLibs { excludes += listOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so") }
    }

    androidResources {
        // Voice models are read straight from the APK; keep them uncompressed so they load fast.
        noCompress += listOf("onnx")
    }
}

// The built-in voice engine + voices (~75 MB) aren't kept in git. If they're missing, download them
// before anything else runs, so the build works even if the workflow step is missing or skipped.
val voiceLib = file("libs/sherpa-onnx-1.13.8.aar")
val voiceModel = file("src/main/assets/voices/jenny/model.onnx")
val voicePack = file("src/main/assets/voices/jenny/.pack")
val fetchVoice by tasks.registering(Exec::class) {
    description = "Downloads Daysum's built-in voice (scripts/fetch-voice.sh)."
    workingDir = rootProject.projectDir
    commandLine("bash", "scripts/fetch-voice.sh")
    onlyIf { !voiceLib.exists() || !voiceModel.exists() || !voicePack.exists() || !voicePack.readText().contains("int8") }
}
tasks.configureEach {
    if (name != "fetchVoice" && name != "clean" && !name.startsWith("prepareKotlinBuildScriptModel")) dependsOn(fetchVoice)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    // Room schema history, needed to write safe migrations in future versions.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.work.runtime.ktx)

    // Built-in natural voice (offline neural text-to-speech). Downloaded by scripts/fetch-voice.sh.
    implementation(files("libs/sherpa-onnx-1.13.8.aar"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
