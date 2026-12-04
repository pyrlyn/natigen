// Shared Kotlin/Native setup: every module builds for the same native targets only (no JVM).
plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

kotlin {
    macosArm64()
    linuxX64()
    linuxArm64()

    compilerOptions {
        allWarningsAsErrors.set(true)
        optIn.add("kotlinx.cinterop.ExperimentalForeignApi")
    }
}

// Print assertion messages (e.g. golden-file diffs) in the build log, not only in the HTML report.
tasks.withType<AbstractTestTask>().configureEach {
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
