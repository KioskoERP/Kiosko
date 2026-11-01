plugins { id("com.android.library"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android { namespace = "com.naxa.core"; compileSdk = 35; defaultConfig { minSdk = 26 }; buildFeatures { compose = true } }
dependencies { implementation(platform("androidx.compose:compose-bom:2025.05.00")); implementation("androidx.compose.ui:ui"); implementation("androidx.compose.material3:material3") }
