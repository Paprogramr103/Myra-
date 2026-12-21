pluginManagement {
  // Resolve Kotlin Compose compiler directly from its published implementation artifact.
  // This avoids relying on the plugin marker artifact when CI mirrors lag behind.
  resolutionStrategy {
    eachPlugin {
      if (requested.id.id == "org.jetbrains.kotlin.plugin.compose") {
        useModule("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${requested.version}")
      }
    }
  }
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}


dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
  }
}

rootProject.name = "MYRA"

include(":app")
