plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
val supabaseUrl = providers.gradleProperty("SUPABASE_URL").orElse("").get().replace("\\", "\\\\").replace("\"", "\\\"")
val supabasePublishableKey = providers.gradleProperty("SUPABASE_PUBLISHABLE_KEY").orElse("").get().replace("\\", "\\\\").replace("\"", "\\\"")
android {
    namespace = "com.naxa.kiosko"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.naxa.kiosko"
         minSdk = 26
         targetSdk = 35
         versionCode = 1
         versionName = "0.1.0"
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$supabasePublishableKey\"")
    }
    // Keep Java, Kotlin and KAPT bytecode targets aligned on the CI JDK 17 toolchain.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures { compose = true; buildConfig = true }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val store = System.getenv("KIOSKO_KEYSTORE_FILE")
            val alias = System.getenv("KIOSKO_KEY_ALIAS")
            val storePassword = System.getenv("KIOSKO_KEYSTORE_PASSWORD")
            val keyPassword = System.getenv("KIOSKO_KEY_PASSWORD")
            if (store != null && alias != null && storePassword != null && keyPassword != null) {
                signingConfig = signingConfigs.create("privateRelease") {
                    storeFile = file(store); storeType = "jks"; this.keyAlias = alias
                    this.storePassword = storePassword; this.keyPassword = keyPassword
                }
            } else {
                // Configure a debug fallback for non-release tasks; release task guard below fails closed.
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }
}
dependencies { implementation(project(":core:shared")); implementation(platform("androidx.compose:compose-bom:2025.05.00")); implementation("androidx.activity:activity-compose:1.10.1"); implementation("androidx.compose.ui:ui"); implementation("androidx.compose.ui:ui-tooling-preview"); implementation("androidx.compose.material3:material3"); implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0"); debugImplementation("androidx.compose.ui:ui-tooling") }

// Google Services is activated only when a real google-services.json is supplied.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// A release APK must never be emitted with the debug certificate.
tasks.configureEach {
    if (name.contains("Release", ignoreCase = true)) {
        doFirst {
            val required = listOf("KIOSKO_KEYSTORE_FILE", "KIOSKO_KEY_ALIAS", "KIOSKO_KEYSTORE_PASSWORD", "KIOSKO_KEY_PASSWORD")
            val missing = required.filter { System.getenv(it).isNullOrBlank() }
            check(missing.isEmpty()) { "Private release signing is not configured: ${missing.joinToString()}" }
            val store = System.getenv("KIOSKO_KEYSTORE_FILE")
            check(store != null && file(store).exists()) { "KIOSKO_KEYSTORE_FILE does not exist" }
            check(!file(store!!).canonicalPath.startsWith(rootProject.projectDir.canonicalPath + "/")) { "Keystore must be stored outside the repository" }
        }
    }
}
