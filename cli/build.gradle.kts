plugins {
    id("natigen.native")
}

kotlin {
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.executable {
            baseName = "natigen"
            entryPoint = "io.github.pyrlyn.natigen.main"
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(project(":core"))
            implementation(project(":clang"))
            implementation(project(":backend-def"))
            implementation(project(":backend-jvm"))
            implementation(libs.clikt.core)
            implementation(libs.kotlinx.io.core)
            implementation(libs.ktoml.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// Golden tests read their fixtures from the repository, wherever Gradle runs the test binary.
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>().configureEach {
    environment("NATIGEN_FIXTURES", rootProject.file("fixtures").absolutePath)
    providers.environmentVariable("NATIGEN_UPDATE_GOLDEN").orNull?.let { environment("NATIGEN_UPDATE_GOLDEN", it) }
    inputs.dir(rootProject.file("fixtures"))
}
