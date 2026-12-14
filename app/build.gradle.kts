import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

val keyProps = Properties()
val keyPropsFile: File? = listOfNotNull(
    System.getenv("FEDISCROBBLE_KEYSTORE_PROPERTIES")?.takeIf { it.isNotBlank() }?.let { File(it) },
    File(System.getProperty("user.home"), ".config/fediscrobble-signing/key.properties"),
    rootProject.file("keystore.properties"),
).firstOrNull { it.isFile }

if (keyPropsFile != null) {
    FileInputStream(keyPropsFile).use { keyProps.load(it) }
}

val releaseStoreFile: File? = (
    System.getenv("FEDISCROBBLE_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
        ?: (keyProps["storeFile"] as String?)?.trim()?.takeIf { it.isNotEmpty() }
)?.let { path ->
    val candidate = File(path)
    if (candidate.isAbsolute) candidate else rootProject.file(path)
}
val releaseStorePassword: String? =
    System.getenv("FEDISCROBBLE_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
        ?: (keyProps["storePassword"] as String?)?.trim()?.takeIf { it.isNotEmpty() }
val releaseKeyAlias: String? =
    System.getenv("FEDISCROBBLE_KEY_ALIAS")?.takeIf { it.isNotBlank() }
        ?: (keyProps["keyAlias"] as String?)?.trim()?.takeIf { it.isNotEmpty() }
val releaseKeyPassword: String? =
    System.getenv("FEDISCROBBLE_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
        ?: (keyProps["keyPassword"] as String?)?.trim()?.takeIf { it.isNotEmpty() }

android {
    namespace = "app.fediscrobble.android"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "app.fediscrobble.android"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (releaseStoreFile != null && releaseStoreFile.isFile) {
                storeFile = releaseStoreFile
            }
            if (releaseStorePassword != null) {
                storePassword = releaseStorePassword
            }
            if (releaseKeyAlias != null) {
                keyAlias = releaseKeyAlias
            }
            if (releaseKeyPassword != null) {
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            manifestPlaceholders["usesCleartextTraffic"] = true
        }
        release {
            manifestPlaceholders["usesCleartextTraffic"] = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-Werror")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

gradle.taskGraph.whenReady {
    val releasePackagingScheduled = allTasks.any { task ->
        task.path.startsWith(":app:") &&
            (task.name.startsWith("assemble") ||
                task.name.startsWith("package") ||
                task.name.startsWith("bundle")) &&
            task.name.endsWith("Release")
    }
    val signingReady = releaseStoreFile != null &&
        releaseStoreFile.isFile &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()
    if (releasePackagingScheduled && !signingReady) {
        throw GradleException(
            "Release signing requires ~/.config/fediscrobble-signing/key.properties or FEDISCROBBLE_KEYSTORE_* env vars."
        )
    }
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    testImplementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
