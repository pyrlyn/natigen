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

// Debian keeps some headers (curl) and libraries in multiarch directories.
val multiarch = "x86_64-linux-gnu"
val linuxOptions = listOf(
    "--platform-compiler-opt=linux:-I/usr/include/$multiarch",
    "--platform-compiler-opt=linux:-I/usr/include",
    "--platform-linker-opt=linux:-L/usr/lib/$multiarch",
    // Host libraries may reference glibc symbols newer than the Kotlin/Native sysroot.
    "--platform-linker-opt=linux:--allow-shlib-undefined",
)

data class Library(val name: String, val header: String, val link: String)

val libraries = listOf(
    Library("zlib", "zlib.h", "-lz"),
    Library("sqlite3", "sqlite3.h", "-lsqlite3"),
    Library("curl", "curl/curl.h", "-lcurl"),
)

fun headerPath(include: String, header: String): String =
    listOf("$include/$header", "$include/$multiarch/$header").firstOrNull { file(it).exists() } ?: "$include/$header"

kotlin {
    val target = if (isMacOs) macosArm64() else linuxX64()
    target.apply {
        for (library in libraries) {
            val generate = tasks.register<Exec>("generate${library.name.replaceFirstChar(Char::uppercase)}Def") {
                val output = layout.buildDirectory.file("natigen/${library.name}.def")
                dependsOn(":cli:linkDebugExecutable${hostTarget.replaceFirstChar(Char::uppercase)}")
                inputs.file(natigen)
                outputs.file(output)
                commandLine(
                    listOf(natigen.asFile.path, headerPath(sdkInclude.get(), library.header), "-o", output.get().asFile.path) +
                        listOf("--package=e2e.${library.name}", "--linker-opt=${library.link}") + linuxOptions,
                )
            }
            compilations.getByName("main").cinterops.create(library.name) {
                definitionFile.set(generate.map { layout.buildDirectory.file("natigen/${library.name}.def").get() })
                // Kotlin/Native ships platform.zlib (and platform.sqlite3 on macOS); without this,
                // cinterop would reuse those and the test would not exercise natigen's .def.
                extraOpts("-no-default-libs")
            }
        }
    }
    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
    compilerOptions {
        optIn.add("kotlinx.cinterop.ExperimentalForeignApi")
    }
}
