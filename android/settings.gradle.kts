pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// Derleme varsayılan olarak internete çıkmaz; bağımlılıklar yerel önbellekten okunur.
// (`org.gradle.offline` diye bir Gradle özelliği yoktur, gradle.properties'ten açılamaz.)
// Yeni bağımlılık indirmek için: ./gradlew <görev> -Ponline
if (!providers.gradleProperty("online").isPresent) {
    gradle.startParameter.isOffline = true
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "SocialMediaScraper"
include(":app")
