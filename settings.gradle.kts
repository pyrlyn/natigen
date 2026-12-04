rootProject.name = "natigen"

pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

include(":core", ":clang", ":backend-def", ":backend-jvm", ":cli", ":e2e")
