plugins {
    id("natigen.native")
}

// The tag build passes -Pnatigen.version. Local and PR builds read VERSION. The constant is linked
// into the binary so `natigen --version` does not depend on a file next to the executable.
val natigenVersion = providers.gradleProperty("natigen.version")
    .orElse(providers.fileContents(rootProject.layout.projectDirectory.file("VERSION")).asText.map { it.trim() })

val generateNatigenVersion = tasks.register("generateNatigenVersion") {
    val version = natigenVersion
    val outputFile = layout.buildDirectory.file("generated/natigenVersion/io/github/pyrlyn/natigen/NatigenVersion.kt")
    inputs.property("version", version)
    outputs.file(outputFile)
    doLast {
        val resolved = version.get()
        require(Regex("""[0-9A-Za-z.+-]+""").matches(resolved)) {
            "natigen version contains characters that cannot be embedded in source: $resolved"
        }
        val file = outputFile.get().asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package io.github.pyrlyn.natigen

            internal const val NATIGEN_VERSION: String = "$resolved"
            """.trimIndent() + "\n",
        )
    }
}

kotlin {
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.executable {
            baseName = "natigen"
            entryPoint = "io.github.pyrlyn.natigen.main"
        }
    }
    sourceSets {
        commonMain {
            kotlin.srcDir(layout.buildDirectory.dir("generated/natigenVersion"))
            dependencies {
                implementation(project(":core"))
                implementation(project(":clang"))
                implementation(project(":backend-def"))
                implementation(project(":backend-jvm"))
                implementation(libs.clikt.core)
                implementation(libs.kotlinx.io.core)
                implementation(libs.ktoml.core)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
    dependsOn(generateNatigenVersion)
}

// Golden tests read their fixtures from the repository, wherever Gradle runs the test binary.
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>().configureEach {
    environment("NATIGEN_FIXTURES", rootProject.file("fixtures").absolutePath)
    providers.environmentVariable("NATIGEN_UPDATE_GOLDEN").orNull?.let { environment("NATIGEN_UPDATE_GOLDEN", it) }
    inputs.dir(rootProject.file("fixtures"))
}
