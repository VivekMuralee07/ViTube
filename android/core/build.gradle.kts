// Code shared by ViTube and ViMusic: YouTube access (NewPipe Extractor), models,
// stream selection / DASH building, the YouTube media data source, updates.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
}

android {
    namespace = "com.vitube.core"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
    }
}

dependencies {
    api(libs.newpipe.extractor)
    api(libs.okhttp)
    api(libs.serialization.json)
    api(libs.coroutines.android)
    api(libs.core.ktx)
    api(libs.media3.exoplayer)
    api(libs.media3.exoplayer.hls)
    api(libs.media3.exoplayer.dash)
    api(libs.media3.datasource.okhttp)
    coreLibraryDesugaring(libs.desugar)
}
