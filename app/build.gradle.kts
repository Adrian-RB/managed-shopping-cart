import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val sourceRevision = providers.gradleProperty("sourceRevision").orNull
    ?.takeIf { it.matches(Regex("[0-9a-f]{40}")) } ?: "Unavailable"
// Only the registered project-specific development key may sign DEV packages.
val devSigningNames = listOf("DEV_KEYSTORE_PATH", "DEV_KEYSTORE_PASSWORD", "DEV_KEY_ALIAS", "DEV_KEY_PASSWORD")
val devSigningValues = devSigningNames.associateWith { providers.environmentVariable(it).orNull }
val hasDevSigning = devSigningValues.values.all { !it.isNullOrBlank() }
require(hasDevSigning || devSigningValues.values.all { it.isNullOrBlank() }) {
    "Incomplete development signing configuration. Supply all four DEV signing environment variables."
}
if (hasDevSigning) {
    val fingerprint = try {
        val keyStore = KeyStore.getInstance("PKCS12")
        val password = devSigningValues.getValue("DEV_KEYSTORE_PASSWORD")!!.toCharArray()
        try {
            file(devSigningValues.getValue("DEV_KEYSTORE_PATH")!!).inputStream().use { keyStore.load(it, password) }
            val alias = devSigningValues.getValue("DEV_KEY_ALIAS")!!
            require(keyStore.isKeyEntry(alias))
            val cert = requireNotNull(keyStore.getCertificate(alias))
            MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                .joinToString("") { "%02X".format(it.toInt() and 0xff) }
        } finally {
            password.fill('\u0000')
        }
    } catch (_: Exception) {
        throw GradleException("Development signing keystore could not be validated. Check protected signing configuration.")
    }
    require(fingerprint == "42FE1F91C1910DFC0973C71F1B22CFCF20C0BF67D122490AE4AEF14F2BCD9555") {
        "Development signing certificate does not match registered identity."
    }
}
android {
    namespace = "com.managedshoppingcart.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.managedshoppingcart.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.0.5-dev"
        buildConfigField("String", "SOURCE_REVISION", "\"$sourceRevision\"")
    }
    signingConfigs {
        if (hasDevSigning) {
            create("persistentDev") {
                storeFile = file(devSigningValues.getValue("DEV_KEYSTORE_PATH")!!)
                storePassword = devSigningValues.getValue("DEV_KEYSTORE_PASSWORD")
                keyAlias = devSigningValues.getValue("DEV_KEY_ALIAS")
                keyPassword = devSigningValues.getValue("DEV_KEY_PASSWORD")
                storeType = "PKCS12"
            }
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
            signingConfig = if (hasDevSigning) signingConfigs.getByName("persistentDev") else null
        }
        release {
            isMinifyEnabled = false
        }
    }
    buildFeatures {
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
dependencies {
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    testImplementation("junit:junit:4.13.2")
}

// Secret-free compile/test/lint remains possible; packaging must not silently use another key.
tasks.configureEach {
    if (name == "packageDebug" || name == "assembleDebug" || name == "bundleDebug") {
        doFirst {
            check(hasDevSigning) { "Persistent registered development signing is required for APK or bundle packaging." }
        }
    }
}
