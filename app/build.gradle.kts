plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Spike S1 builds the app at several target SDK levels to compare sandbox
// rules: ./gradlew assembleDebug -PnbTargetSdk=28
// Each level gets its own application id so they can be installed side by side.
val nbTargetSdk: Int? = (findProperty("nbTargetSdk") as String?)?.toInt()

android {
    namespace = "org.nestbox.app"
    compileSdk = 36

    defaultConfig {
        // NestPilot is a separate app built on Nestbox; a distinct
        // applicationId lets it be installed next to Nestbox itself.
        applicationId = "org.nestpilot.app"
        minSdk = 29
        targetSdk = nbTargetSdk ?: 36
        // Releases (docs/specs/release.md): MAJOR.MINOR.PATCH, and the code
        // MAJOR * 10000 + MINOR * 100 + PATCH. The tag is v<versionName>.
        versionCode = 10013
        versionName = "1.0.13"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (nbTargetSdk != null) {
            applicationIdSuffix = ".t$nbTargetSdk"
        }
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                // -PnbGlErrors: log host GL errors caused by guest calls.
                if (hasProperty("nbGlErrors")) arguments += "-DNB_GL_ERRORS=ON"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        aidl = true
    }

    // The GPU renderer (renderer/, card G7).
    externalNativeBuild {
        cmake {
            path = file("../renderer/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    packaging {
        jniLibs {
            // The loader and test programs are executables named lib*.so.
            // They must be extracted to nativeLibraryDir so they can be exec'd,
            // and must not be stripped or rewritten by the packager.
            useLegacyPackaging = true
            keepDebugSymbols += "**/*.so"
        }
    }

    // Not in the APK: AGP's dependency list, encrypted for Google Play with
    // a random key, would make every build differ (docs/specs/release.md).
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        // Low target SDK variants exist only for spike S1.
        disable += "ExpiredTargetSdkVersion"
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// The guest system's network and display apps (guest-net/, guest-display/),
// packaged as assets and copied into the container by GuestFiles.kt.
val guestAssets = layout.buildDirectory.dir("generated/guestAssets")
val copyGuestApks = tasks.register<Copy>("copyGuestApks") {
    dependsOn(":guest-net:assembleRelease", ":guest-net:assemblePlatform", ":guest-display:assembleRelease",
        ":guest-location:assembleRelease")
    from(project(":guest-net").layout.buildDirectory.file("outputs/apk/release/guest-net-release.apk")) {
        rename { "NestboxNet.apk" }
    }
    // Signed with AOSP's test platform key, for Android 11 and later.
    from(project(":guest-net").layout.buildDirectory.file("outputs/apk/platform/guest-net-platform.apk")) {
        rename { "NestboxNet-platform.apk" }
    }
    from(project(":guest-display").layout.buildDirectory.file("outputs/apk/release/guest-display-release.apk")) {
        rename { "NestboxDisplay.apk" }
    }
    from(project(":guest-location").layout.buildDirectory.file("outputs/apk/release/guest-location-release.apk")) {
        rename { "NestboxLocation.apk" }
    }
    into(guestAssets.map { it.dir("guest") })
}
android.sourceSets.getByName("main").assets.srcDir(guestAssets)
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }
    .configureEach { dependsOn(copyGuestApks) }
// Lint reads the assets too (release builds run lint-vital tasks).
tasks.matching { it.name.contains("Lint") || it.name.startsWith("lint") }
    .configureEach { dependsOn(copyGuestApks) }

// Tiny arm64 guest helper for identity profiles on Android 12+: init starts it
// when system_server starts. It temporarily sets ro.boot.qemu=1 while
// ClipboardService creates its emulator clipboard bridge, restores 0 right
// after, and restarts the camera provider (DeviceProfiles.kt). Built from
// source with the NDK that also builds the renderer.
val clipbridgeAssetDir = layout.buildDirectory.dir("generated/clipbridgeAssets")
val buildClipbridge = tasks.register<Exec>("buildClipbridge") {
    val source = file("src/main/cpp/clipbridge.c")
    val osName = System.getProperty("os.name").lowercase()
    val windows = osName.contains("windows")
    val host = when {
        windows -> "windows-x86_64"
        osName.contains("mac") -> "darwin-x86_64"
        else -> "linux-x86_64"
    }
    val toolchain = android.ndkDirectory.resolve("toolchains/llvm/prebuilt/$host")
    val compiler = toolchain.resolve("bin/clang" + if (windows) ".exe" else "")
    val output = clipbridgeAssetDir.map { it.file("clipbridge") }
    inputs.file(source)
    outputs.file(output)
    commandLine(
        compiler.absolutePath,
        "--target=aarch64-linux-android31",
        "--sysroot=${toolchain.resolve("sysroot").absolutePath}",
        "-O2", "-Wall", "-Wextra", "-Werror", "-s",
        "-o", output.get().asFile.absolutePath,
        source.absolutePath,
    )
    doFirst { output.get().asFile.parentFile.mkdirs() }
}
android.sourceSets.getByName("main").assets.srcDir(clipbridgeAssetDir)
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }
    .configureEach { dependsOn(buildClipbridge) }
tasks.matching { it.name.contains("Lint") || it.name.startsWith("lint") }
    .configureEach { dependsOn(buildClipbridge) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    // Official on-device inference runtime for the LiteRT-LM models offered
    // in the local-model screen. Apache-2.0; see CREDITS.md.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    // On-device OCR for the phone agent's screenshot fallback. The bundled
    // Chinese model reads Chinese and Latin text without a Google account or
    // network; see CREDITS.md.
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    // Wireless debugging pairing (phone check): libadb from the pinned source
    // in third_party/, BouncyCastle for its certificate, Conscrypt for TLS 1.3.
    implementation(project(":third_party:libadb"))
    implementation(libs.bouncycastle.bcpkix)
    implementation(libs.conscrypt.android)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
