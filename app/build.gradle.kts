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
        versionName = (project.findProperty("ciVersionName") as String?) ?: "2.0.0"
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
            // proguard-rules.pro; the game has no reflection of its own, and AndroidX / Compose bring their own keep rules.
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
    buildFeatures { compose = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    // All the recorded sound is Ogg Vorbis and the textures are JPEG (already compressed: deflating them again only costs install time).
    androidResources { noCompress += listOf("ogg", "jpg") }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// The unit tests print what they measure (FollowBehaviorTest: how the orb behaves over whole runs): show it in the CI log, not only for failures.
tasks.withType<Test>().configureEach {
    testLogging { showStandardStreams = true }
}
