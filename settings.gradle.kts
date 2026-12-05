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
    }
}

rootProject.name = "RepostZap"

include(
    ":app",
    ":core:model",
    ":core:designsystem",
    ":core:ui",
    ":core:data",
    ":core:session",
    ":feature:dashboard",
    ":feature:connect",
    ":feature:scanner",
    ":feature:cleaner",
    ":feature:history",
    ":feature:referrals",
)
