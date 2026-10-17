import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
// Build reproducible APKs once optional credentials are supplied by Android Studio
// environment variables or GitHub Actions secrets. Never commit keystores/passwords.
val mpReleaseStore = System.getenv("MEDPREP_RELEASE_KEYSTORE")
val mpReleasePassword = System.getenv("MEDPREP_RELEASE_STORE_PASSWORD")
val mpReleaseAlias = System.getenv("MEDPREP_RELEASE_KEY_ALIAS")
val mpReleaseKeyPassword = System.getenv("MEDPREP_RELEASE_KEY_PASSWORD")
val mpReleaseConfigured = listOf(mpReleaseStore, mpReleasePassword, mpReleaseAlias, mpReleaseKeyPassword)
    .all { !it.isNullOrBlank() }
val mpDebugStore = System.getenv("MEDPREP_DEBUG_KEYSTORE")
val mpDebugPassword = System.getenv("MEDPREP_DEBUG_STORE_PASSWORD")
val mpDebugAlias = System.getenv("MEDPREP_DEBUG_KEY_ALIAS")
val mpDebugKeyPassword = System.getenv("MEDPREP_DEBUG_KEY_PASSWORD")
val mpDebugConfigured = listOf(mpDebugStore, mpDebugPassword, mpDebugAlias, mpDebugKeyPassword)
    .all { !it.isNullOrBlank() }
val mpDebugProvided = listOf(mpDebugStore, mpDebugPassword, mpDebugAlias, mpDebugKeyPassword)
    .any { !it.isNullOrBlank() }
require(!mpDebugProvided || mpDebugConfigured) {
    "Incomplete MEDPREP_DEBUG_* signing configuration. Set all four values or none."
}
if (mpDebugConfigured) {
    require(file(mpDebugStore!!).isFile) { "MEDPREP_DEBUG_KEYSTORE file not found" }
}
val mpReleaseProvided = listOf(mpReleaseStore, mpReleasePassword, mpReleaseAlias, mpReleaseKeyPassword)
    .any { !it.isNullOrBlank() }
require(!mpReleaseProvided || mpReleaseConfigured) {
    "Incomplete MEDPREP_RELEASE_* signing configuration. Set all four values or none."
}
if (mpReleaseConfigured) {
    require(file(mpReleaseStore!!).isFile) { "MEDPREP_RELEASE_KEYSTORE file not found" }
}

android {
    namespace = "app.qbankpractice"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.qbankpractice"
        minSdk = 26
        targetSdk = 34
        // Must increase monotonically for Android installs to update safely.
        versionCode = 10900
        versionName = "1.9.0-rc1"
    }
    signingConfigs {
        if (mpReleaseConfigured) {
            create("medprepRelease") {
                storeFile = file(mpReleaseStore!!)
                storePassword = mpReleasePassword!!
                keyAlias = mpReleaseAlias!!
                keyPassword = mpReleaseKeyPassword!!
            }
        }
        if (mpDebugConfigured) {
            create("medprepDev") {
                storeFile = file(mpDebugStore!!)
                storePassword = mpDebugPassword!!
                keyAlias = mpDebugAlias!!
                keyPassword = mpDebugKeyPassword!!
            }
        }
    }
    buildTypes {
        debug {
            // Side-by-side install: debug builds never overwrite the user’s existing Medprep data.
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-debug"
            if (mpDebugConfigured) signingConfig = signingConfigs.getByName("medprepDev")
        }
        release {
            isDebuggable = false
            if (mpReleaseConfigured) signingConfig = signingConfigs.getByName("medprepRelease")
            isMinifyEnabled = false
            isShrinkResources = false
        }
        create("next") {
            // Dedicated PERSONAL preview; distinct from the installed Medprep and
            // from disposable *.dev debug builds. It is NOT a debuggable APK.
            initWith(getByName("release"))
            applicationIdSuffix = ".next"
            versionNameSuffix = "-next"
            isDebuggable = false
            // No release certificate is used for this parallel-install variant.
            // CI builds an unsigned package and its owner signs it privately with
            // the separate Medprep Next key after validation.
            signingConfig = null
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}
dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.6.1")
}

/**
 * The original app used PDF.js v3.11.174. Download matching engine and worker
 * into the packaged assets at build time. They are NEVER loaded from the network
 * on the user's device, so importing and studying remain fully offline.
 * Copies shipped from the original APK are also accepted.
 */
val preparePdfJs = tasks.register("preparePdfJs") {
    val directory = file("src/main/assets")
    val files = mapOf(
        "pdf.min.js" to "5b5799e6f8c680663207ac5b42ee14eed2a406fa7af48f50c154f0c0b1566946",
        "pdf.worker.min.js" to "feabdf309770ed24bba31a5467836cdc8cf639c705af27d52b585b041bb8527b"
    )
    doLast {
        directory.mkdirs()
        for ((name, expectedHash) in files) {
            val dest = directory.resolve(name)
            if (!dest.exists()) {
                val url = "https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/" + name
                val tmp = directory.resolve(name + ".tmp")
                try {
                    URI(url).toURL().openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
                    tmp.copyTo(dest, overwrite = true)
                } finally { tmp.delete() }
            }
            val actual = MessageDigest.getInstance("SHA-256")
                .digest(dest.readBytes()).joinToString("") { b -> "%02x".format(b.toInt() and 0xff) }
            check(actual.equals(expectedHash, ignoreCase = true)) {
                "Unexpected PDF.js asset " + name + " checksum. Copy the original v1.8.1 assets or verify the CDN download."
            }
        }
    }
}
tasks.named("preBuild") { dependsOn(preparePdfJs) }

// Android permits generating an *unsigned* release APK. In Medprep this would
// be misleading and could never update an existing signed installation.
// The release variant therefore refuses to build unless all credentials exist.
// Debug builds can remain independent, and never need the private release key.
val verifyMedprepReleaseSigning = tasks.register("verifyMedprepReleaseSigning") {
    group = "verification"
    description = "Require stable release signing credentials before assembling a release candidate"
    doLast {
        check(mpReleaseConfigured) {
            "Release APK blocked: supply MEDPREP_RELEASE_KEYSTORE, " +
                "MEDPREP_RELEASE_STORE_PASSWORD, MEDPREP_RELEASE_KEY_ALIAS and MEDPREP_RELEASE_KEY_PASSWORD."
        }
        check(file(mpReleaseStore!!).isFile) { "Release signing keystore missing" }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    dependsOn(verifyMedprepReleaseSigning)
}

