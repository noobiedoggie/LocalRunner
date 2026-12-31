plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.localrunner"
    compileSdk = 36
    ndkVersion = "29.0.13113456"

    defaultConfig {
        applicationId = "com.localrunner"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { cmake { arguments += "-DCMAKE_BUILD_TYPE=Release" } }
    }

    // CI passes a keystore through env vars so every build can update the installed app;
    // without one the release APK is signed with the debug key.
    val ks = System.getenv("LR_KEYSTORE")
    signingConfigs {
        if (ks != null) create("release") {
            storeFile = file(ks)
            storePassword = System.getenv("LR_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("LR_KEY_ALIAS")
            keyPassword = System.getenv("LR_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }
    // ggml picks its CPU variant at runtime from nativeLibraryDir, so the .so files must be extracted.
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

// UI screenshots, CI only: ./gradlew -Pscreens :app:recordPaparazziDebug
if (providers.gradleProperty("screens").isPresent) {
    apply(plugin = "app.cash.paparazzi")
    android.sourceSets.getByName("test").java.srcDir("src/screens/kotlin")
    // Paparazzi 2 is built for Java 21; the app itself stays on 17.
    tasks.withType<Test>().configureEach {
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    }
}

dependencies {
    implementation(project(":sd"))
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.12.2")
    implementation("androidx.browser:browser:1.8.0")
    implementation("io.github.kyant0:backdrop:1.0.6")  // liquid glass: backdrop blur and lens refraction
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")  // android.jar has only stubs of org.json
}
