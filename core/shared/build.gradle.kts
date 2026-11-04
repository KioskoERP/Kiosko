import java.net.URL
import java.security.MessageDigest

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
}

android {
    namespace = "com.naxa.core"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    // Keep Java, Kotlin and KAPT bytecode targets aligned on the CI JDK 17 toolchain.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    // Offline-first persistence and durable scheduling shared by all seven APKs.
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    implementation("net.zetetic:sqlcipher-android:4.20.0@aar")
    implementation("androidx.sqlite:sqlite:2.7.0")
    kapt("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation(platform("com.google.firebase:firebase-bom:35.1.0"))
    implementation("com.google.firebase:firebase-messaging")
}

// Prompt 0.9 — provision the official Poppins font as a generated Android resource.
// The binary is fetched at BUILD time, checksum-verified against the upstream Git blob,
// and packaged into each consuming APK. No runtime network access is required.
val generatedPrompt09Fonts = layout.buildDirectory.dir("generated/prompt09Fonts")
val poppinsResourceFile = generatedPrompt09Fonts.map { it.file("res/font/poppins_regular.ttf") }
val poppinsOverridePath = providers.gradleProperty("poppinsFontFile")
    .orElse(providers.environmentVariable("POPPINS_FONT_FILE"))
    .orElse("")
val fetchPrompt09Poppins = tasks.register("fetchPrompt09Poppins") {
    inputs.property("poppinsOverridePath", poppinsOverridePath)
    outputs.file(poppinsResourceFile)

    doLast {
        val destination = poppinsResourceFile.get().asFile
        val expectedGitBlobSha = "0bda228ade88b0bb5aac7da2c881d0c3f64d0817"

        fun gitBlobSha(bytes: ByteArray): String {
            val header = "blob ${bytes.size}\u0000".toByteArray(Charsets.US_ASCII)
            val digest = MessageDigest.getInstance("SHA-1")
            digest.update(header)
            digest.update(bytes)
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun validate(bytes: ByteArray, origin: String) {
            check(bytes.size > 50_000) { "Poppins payload from $origin is unexpectedly small (${bytes.size} bytes)" }
            val isTrueType = bytes.size >= 4 && bytes[0] == 0.toByte() &&
                bytes[1] == 1.toByte() && bytes[2] == 0.toByte() && bytes[3] == 0.toByte()
            check(isTrueType) { "Poppins payload from $origin is not a TrueType font" }
            val actual = gitBlobSha(bytes)
            check(actual == expectedGitBlobSha) {
                "Poppins checksum mismatch from $origin: expected $expectedGitBlobSha, got $actual"
            }
        }

        val localOverride = poppinsOverridePath.orNull?.takeIf { it.isNotBlank() }

        if (localOverride != null) {
            val overrideFile = file(localOverride)
            check(overrideFile.isFile) { "POPPINS_FONT_FILE/poppinsFontFile points to a missing file: $localOverride" }
            val bytes = overrideFile.readBytes()
            validate(bytes, overrideFile.absolutePath)
            destination.parentFile.mkdirs()
            destination.writeBytes(bytes)
            logger.lifecycle("Prompt 0.9: installed verified local Poppins font from ${overrideFile.absolutePath}")
        } else if (destination.isFile) {
            validate(destination.readBytes(), destination.absolutePath)
            logger.lifecycle("Prompt 0.9: verified cached Poppins font at ${destination.absolutePath}")
        } else {
            val sources = listOf(
                "https://raw.githubusercontent.com/google/fonts/main/ofl/poppins/Poppins-Regular.ttf",
                "https://github.com/google/fonts/raw/refs/heads/main/ofl/poppins/Poppins-Regular.ttf",
            )
            var downloaded: ByteArray? = null
            val failures = mutableListOf<String>()
            for (source in sources) {
                try {
                    val connection = URL(source).openConnection()
                    connection.connectTimeout = 15_000
                    connection.readTimeout = 30_000
                    connection.setRequestProperty("User-Agent", "Kiosko-Prompt09-FontBootstrap")
                    val candidate = connection.getInputStream().use { it.readAllBytes() }
                    validate(candidate, source)
                    downloaded = candidate
                    break
                } catch (failure: Exception) {
                    failures += "$source -> ${failure.javaClass.simpleName}: ${failure.message}"
                }
            }
            val bytes = downloaded ?: error(
                "Unable to provision official Poppins Regular. Enable build-time access to GitHub, " +
                    "or provide a verified file at ${destination.absolutePath}. Attempts: ${failures.joinToString(" | ")}"
            )
            destination.parentFile.mkdirs()
            destination.writeBytes(bytes)
            logger.lifecycle("Prompt 0.9: installed verified Poppins Regular (${bytes.size} bytes; Git blob $expectedGitBlobSha)")
        }
    }
}

android.sourceSets.getByName("main").res.srcDir(generatedPrompt09Fonts.map { it.dir("res") })
tasks.named("preBuild").configure { dependsOn(fetchPrompt09Poppins) }

kapt { correctErrorTypes = true }
