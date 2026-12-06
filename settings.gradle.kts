pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    // Lets Gradle download a matching JDK when :core:model's jvmToolchain(17) is not installed locally.
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.9.0"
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
