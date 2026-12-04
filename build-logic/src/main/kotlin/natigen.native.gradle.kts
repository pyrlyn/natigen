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
