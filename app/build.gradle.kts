plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.woodlandweave.run"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.woodlandweave.run"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("ciVersionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("ciVersionName") as String?) ?: "8.6.0"
        // The phones' two ARM families (the Racer's multiplayer brings a native WebRTC library: ~5 MB each, packed)
        ndk { abiFilters += setOf("arm64-v8a", "armeabi-v7a") }
        // Multiplayer signalling: public Nostr relays (replaceable), an optional TURN server for hard networks (as in OurPlace)
        buildConfigField("String", "NOSTR_RELAYS", "\"${System.getenv("NOSTR_RELAYS")?.takeIf { it.isNotBlank() } ?: project.findProperty("nostrRelays") ?: "wss://relay.damus.io,wss://nos.lol,wss://relay.primal.net"}\"")
        buildConfigField("String", "TURN_URLS", "\"${System.getenv("TURN_URLS")?.takeIf { it.isNotBlank() } ?: ""}\"")
        buildConfigField("String", "TURN_USERNAME", "\"${System.getenv("TURN_USERNAME")?.takeIf { it.isNotBlank() } ?: ""}\"")
        buildConfigField("String", "TURN_CREDENTIAL", "\"${System.getenv("TURN_CREDENTIAL")?.takeIf { it.isNotBlank() } ?: ""}\"")
    }

    // Release signing: credentials come only from environment variables (GitHub Actions secrets).
    // The same permanent key for every build keeps in-place updates working.
    val keystorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
    signingConfigs {
        create("release") {
            if (!keystorePassword.isNullOrEmpty()) {
                storeFile = file("release.keystore")
                storePassword = keystorePassword
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            // R8: unused code and resources are dropped, the rest is shortened (a smaller APK, a slightly quicker start). The rules are in
            // proguard-rules.pro: the game has no reflection of its own, AndroidX / Compose / OkHttp bring their own keep rules, WebRTC (called from native code) is kept whole.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (!keystorePassword.isNullOrEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs.useLegacyPackaging = true   // the native libraries go in compressed (a smaller download)
    }
    // All the recorded sound is Ogg Vorbis and the textures are JPEG (already compressed: deflating them again only costs install time).
    androidResources { noCompress += listOf("ogg", "jpg", "mp4") }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // The Racer's multiplayer: the phone-to-phone data channel (WebRTC) and the signalling over Nostr relays (WebSocket), as in OurPlace
    implementation("io.getstream:stream-webrtc-android:1.3.8")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// The unit tests print what they measure (FollowBehaviorTest: how the orb behaves over whole runs): show it in the CI log, not only for failures.
tasks.withType<Test>().configureEach {
    testLogging { showStandardStreams = true }
}
