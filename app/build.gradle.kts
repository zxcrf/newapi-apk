import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Optional release signing: provide a keystore via environment variables (used by CI secrets)
// or via a local `keystore.properties` file next to this build script.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val releaseStoreFile: String? = System.getenv("NEWAPI_KEYSTORE_FILE") ?: keystoreProps.getProperty("storeFile")
val releaseStorePassword: String? = System.getenv("NEWAPI_KEYSTORE_PASSWORD") ?: keystoreProps.getProperty("storePassword")
val releaseKeyAlias: String? = System.getenv("NEWAPI_KEY_ALIAS") ?: keystoreProps.getProperty("keyAlias")
val releaseKeyPassword: String? = System.getenv("NEWAPI_KEY_PASSWORD") ?: keystoreProps.getProperty("keyPassword")
val hasReleaseKeystore = !releaseStoreFile.isNullOrBlank() && File(releaseStoreFile).exists()

// Fallback: a committed development key so every CI build carries the SAME signature and APKs can be
// installed over each other. (The auto-generated debug key differs on every CI runner, which makes
// updates fail with a signature mismatch.) Configure a real keystore via secrets for production use.
val devKeystore = project.file("keystore/dev-signing.jks")
val devKeystorePassword = "newapi-admin-dev"

android {
    namespace = "com.newapi.admin"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.newapi.admin"
        minSdk = 26
        targetSdk = 35
        // Every CI build gets a strictly increasing versionCode (run number + 200) so any newer artifact can be
        // installed over an older one without bumping numbers by hand. Local builds use 200.
        val ciRun = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
        versionCode = 200 + (ciRun ?: 0)
        versionName = "1.0.2" + (ciRun?.let { "+build.$it" } ?: "")
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        create("dev") {
            storeFile = devKeystore
            storePassword = devKeystorePassword
            keyAlias = "newapi-admin"
            keyPassword = devKeystorePassword
        }
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("dev")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Fall back to the committed dev key so the release APK stays installable and updatable when no keystore is configured.
            signingConfig = if (hasReleaseKeystore) signingConfigs.getByName("release") else signingConfigs.getByName("dev")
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
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
