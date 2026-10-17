import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "app.qbankpractice"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.qbankpractice"
        minSdk = 26
        targetSdk = 34
        versionCode = 10802
        versionName = "1.8.2-dev"
    }
    buildTypes {
        debug {
            // Side-by-side install: debug builds never overwrite the user’s existing Medprep data.
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.google.android.gms:play-services-auth:22.0.0")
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
