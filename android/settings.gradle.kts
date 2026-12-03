pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // NewPipeExtractor and nanojson are published through JitPack
        maven(url = "https://jitpack.io")
    }
}

rootProject.name = "ViTube"
include(":core", ":app", ":vimusic", ":tv")

// Build against a local NewPipeExtractor checkout instead of JitPack:
//   ./gradlew assembleDebug -PlocalExtractor=../../NewPipeExtractor
providers.gradleProperty("localExtractor").orNull?.let { path ->
    includeBuild(path) {
        dependencySubstitution {
            substitute(module("com.github.TeamNewPipe:NewPipeExtractor")).using(project(":extractor"))
        }
    }
}
