pluginManagement {
    repositories {
        google()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "emotioncontrol"
include(":app", ":core", ":feature-emotions", ":widget", ":feature-regulation", ":feature-empathy")
