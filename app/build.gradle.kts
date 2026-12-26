import java.net.URI
import java.nio.file.Files

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    id("com.google.dagger.hilt.android")
}

/**
 * The server's device page, which the TV's QR code links to, opens "Link a TV" in the phone app.
 * Release links are verified against the server's assetlinks.json, so they skip the chooser.
 */
fun com.android.build.api.dsl.ApplicationBuildType.linkTvPlaceholders(cloudUrl: String) {
    val uri = URI(cloudUrl)
    manifestPlaceholders["linkTvScheme"] = uri.scheme
    manifestPlaceholders["linkTvHost"] = uri.host
}

android {
    testOptions {
        // Robolectric UI tests need the app's resources (strings, themes)
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            val tmpHome = file("${project.layout.buildDirectory.asFile.get().absolutePath}/tmp-user-home")
            tmpHome.mkdirs()
            val m2Link = file("${tmpHome.absolutePath}/.m2")
            if (!m2Link.exists()) {
                val realM2 = file("${System.getProperty("user.home")}/.m2")
                if (realM2.exists()) {
                    try {
                        Files.createSymbolicLink(m2Link.toPath(), realM2.toPath())
                    } catch (_: Exception) {}
                }
            }
            it.systemProperty("user.home", tmpHome.absolutePath)
            // Robolectric reaches into java.io internals that newer JDKs close off
            it.jvmArgs(
                "--add-opens=java.base/java.io=ALL-UNNAMED",
                "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED"
            )
        }
    }
    namespace = "com.armanmaurya.internetradio"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.armanmaurya.internetradio"
        minSdk = 26
        targetSdk = 36
        versionCode = 20
        versionName = "0.10.0"

        if (System.getenv("IS_NIGHTLY_BUILD") == "true") {
            versionCode = (versionCode ?: 18) + (System.getenv("NIGHTLY_RUN_NUMBER")?.toIntOrNull() ?: 0)
            val date = System.getenv("NIGHTLY_DATE") ?: "unknown"
            versionName = "$versionName-$date"
        }

        // Our own server, for accounts. Builds without an address don't offer to sign in.
        buildConfigField("String", "CLOUD_URL", "\"\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("nightly") {
            storeFile = file("radio-nightly.jks")
            storePassword = System.getenv("NIGHTLY_STORE_PASSWORD") ?: ""
            keyAlias = System.getenv("NIGHTLY_KEY_ALIAS") ?: ""
            keyPassword = System.getenv("NIGHTLY_KEY_PASSWORD") ?: ""
        }

        System.getenv("RELEASE_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD") ?: ""
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: ""
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: ""
            }
        }
    }

    androidResources {
        localeFilters += listOf("en", "hi", "tr", "hu", "de", "fr", "ro", "et", "pl", "ru", "es", "it", "pt-rBR", "zh-rCN", "ja")
    }

    flavorDimensions += "store"
    productFlavors {
        create("foss") {
            dimension = "store"
        }
        create("play") {
            dimension = "store"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // The server on this computer, as the emulator sees it. For a phone on USB, run
            // "adb reverse tcp:8080 tcp:8080" and build with -PcloudUrl=http://localhost:8080
            val cloudUrl = providers.gradleProperty("cloudUrl").getOrElse("http://10.0.2.2:8080")
            buildConfigField("String", "CLOUD_URL", "\"$cloudUrl\"")
            linkTvPlaceholders(cloudUrl)
        }
        create("nightly") {
            initWith(getByName("release"))
            applicationIdSuffix = ".nightly"
            versionNameSuffix = "-nightly"
            signingConfig = signingConfigs.getByName("nightly")
            matchingFallbacks += listOf("release")
        }
        release {
            // The production server. Nightly builds start from release, so they use it too.
            buildConfigField("String", "CLOUD_URL", "\"https://api.radiocloudnetwork.com\"")
            linkTvPlaceholders("https://api.radiocloudnetwork.com")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.15"
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation("androidx.compose.material3:material3:1.5.0-alpha26")
    implementation(libs.material.kolor)
    implementation(libs.androidx.compose.material3.windowSizeClass)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.androidx.navigation.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
    ksp(libs.kotlin.metadata.jvm)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.hilt.hilt.navigation.compose)

    implementation(libs.retrofit)
    // Draws the QR code the TV shows for signing in with a phone
    implementation(libs.zxing.core)
    implementation(libs.converter.gson)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)
    implementation(libs.logging.interceptor)
    implementation(libs.compose.markdown)
    implementation(libs.fcast.sdk) {
        exclude(group = "net.java.dev.jna")
    }
    implementation("net.java.dev.jna:jna:5.19.1@aar")
    implementation("com.neovisionaries:nv-i18n:1.29")

    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.car.app)

    implementation(libs.androidx.tv.material)
    implementation(libs.snakeyaml.engine)

    implementation(libs.calvin.reorderable)

    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.documentfile)
    "playImplementation"("com.google.android.play:app-update:2.1.0")
    "playImplementation"("com.google.android.play:app-update-ktx:2.1.0")

    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")

    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}