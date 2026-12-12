plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
    id("com.google.gms.google-services")
}

val supabaseUrl = providers.environmentVariable("SUPABASE_URL").orElse(providers.gradleProperty("SUPABASE_URL")).getOrElse("")
val supabaseAnonKey = providers.environmentVariable("SUPABASE_ANON_KEY").orElse(providers.gradleProperty("SUPABASE_ANON_KEY")).getOrElse("")

android {
    namespace = "com.mozian.imposter"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.mozian.imposter"
        minSdk = 24
        targetSdk = 35
        versionCode = providers.environmentVariable("APP_VERSION_CODE").orElse("1").get().toInt()
        versionName = providers.environmentVariable("APP_VERSION_NAME").orElse("0.1.0").get()
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
        resourceConfigurations += listOf("ar")
    }
    signingConfigs {
        create("release") {
            // never committed: the keystore path and both passwords come from the environment
            val ks = System.getenv("IMPOSTER_KEYSTORE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("IMPOSTER_STORE_PASSWORD")
                keyAlias = System.getenv("IMPOSTER_KEY_ALIAS") ?: "imposter"
                keyPassword = System.getenv("IMPOSTER_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            if (System.getenv("IMPOSTER_KEYSTORE") != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
