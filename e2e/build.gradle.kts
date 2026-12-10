// End-to-end check: natigen writes .def files for real system libraries, cinterop binds them,
// and a Kotlin/Native test program calls into each library.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

val hostOs: String = System.getProperty("os.name")
val isMacOs = hostOs.startsWith("Mac")
val hostTarget = if (isMacOs) "macosArm64" else "linuxX64"
val natigen = rootProject.layout.projectDirectory.file("cli/build/bin/$hostTarget/debugExecutable/natigen.kexe")

val sdkInclude: Provider<String> = if (isMacOs) {
    providers.exec { commandLine("xcrun", "--show-sdk-path") }.standardOutput.asText.map { "${it.trim()}/usr/include" }
} else {
    provider { "/usr/include" }
}

// Debian keeps some headers (curl) in a multiarch directory; the example configs carry the
// matching compiler and linker flags.
val multiarch = "x86_64-linux-gnu"

data class Library(val name: String, val header: String)

val libraries = listOf(
    Library("zlib", "zlib.h"),
    Library("sqlite3", "sqlite3.h"),
    Library("curl", "curl/curl.h"),
)

fun headerPath(include: String, header: String): String =
    listOf("$include/$header", "$include/$multiarch/$header").firstOrNull { file(it).exists() } ?: "$include/$header"

kotlin {
    val target = if (isMacOs) macosArm64() else linuxX64()
    target.apply {
        for (library in libraries) {
            val title = library.name.replaceFirstChar(Char::uppercase)
            val output = layout.buildDirectory.file("natigen/${library.name}.def")
            // examples/<library>/natigen.toml holds the flags; the header path differs per machine,
            // and --package overrides the config's package, so this also exercises CLI > config.
            val arguments = provider {
                listOf(
                    natigen.asFile.path,
                    "--config", rootProject.file("examples/${library.name}/natigen.toml").path,
                    headerPath(sdkInclude.get(), library.header),
                    "-o", output.get().asFile.path,
                    "--package=e2e.${library.name}",
                )
            }
            val generate = tasks.register<Exec>("generate${title}Def") {
                dependsOn(":cli:linkDebugExecutable${hostTarget.replaceFirstChar(Char::uppercase)}")
                inputs.file(natigen)
                inputs.file(rootProject.file("examples/${library.name}/natigen.toml"))
                outputs.file(output)
                commandLine(arguments.get())
            }
            // A second run must find nothing to change: generation is repeatable.
            val check = tasks.register<Exec>("check${title}Def") {
                dependsOn(generate)
                commandLine(arguments.get() + "--check")
            }
            tasks.matching { it.name == "${hostTarget}Test" }.configureEach { dependsOn(check) }
            compilations.getByName("main").cinterops.create(library.name) {
                definitionFile.set(generate.map { layout.buildDirectory.file("natigen/${library.name}.def").get() })
                // Kotlin/Native ships platform.zlib (and platform.sqlite3 on macOS); without this,
                // cinterop would reuse those and the test would not exercise natigen's .def.
                extraOpts("-no-default-libs")
            }
        }
    }
    // Synthetic documented C API: compile the generated Kotlin source against its raw cinterop
    // dependency and exercise the delegation at runtime, without relying on SDK header comments.
    val documentedHeader = layout.projectDirectory.file("fixtures/documentation.h")
    val documentedDir = layout.buildDirectory.dir("natigen-documentation")
    val documentedDef = documentedDir.map { it.file("api.def") }
    val documentedKotlin = documentedDir.map { it.file("api.def.kt") }
    val documentationArgs = provider {
        listOf(natigen.asFile.path, "--no-config", documentedHeader.asFile.path,
            "-o", documentedDef.get().asFile.path, "--package=e2e.documentation", "--documentation=kotlin")
    }
    val generateDocumentation = tasks.register<Exec>("generateDocumentationDef") {
        dependsOn(":cli:linkDebugExecutable${hostTarget.replaceFirstChar(Char::uppercase)}")
        inputs.files(natigen, documentedHeader)
        outputs.files(documentedDef, documentedKotlin)
        commandLine(documentationArgs.get())
    }
    target.compilations.getByName("main").cinterops.create("documentation") {
        definitionFile.set(generateDocumentation.map { documentedDef.get() })
    }
    sourceSets.getByName("${hostTarget}Main").kotlin.srcDir(generateDocumentation.map { documentedDir.get() })
    val checkDocumentation = tasks.register<Exec>("checkDocumentationDef") {
        dependsOn(generateDocumentation)
        commandLine(documentationArgs.get() + "--check")
    }
    tasks.matching { it.name == "${hostTarget}Test" }.configureEach { dependsOn(checkDocumentation) }
    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
    compilerOptions {
        optIn.add("kotlinx.cinterop.ExperimentalForeignApi")
    }
}
