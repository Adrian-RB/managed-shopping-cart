plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val sourceRevision = providers.gradleProperty("sourceRevision").orNull
    ?.takeIf { it.matches(Regex("[0-9a-f]{40}")) } ?: "Unavailable"
android {
    namespace = "com.managedshoppingcart.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.managedshoppingcart.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.0.1-dev"
        buildConfigField("String", "SOURCE_REVISION", "\"$sourceRevision\"")
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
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
    testImplementation("junit:junit:4.13.2")
}
