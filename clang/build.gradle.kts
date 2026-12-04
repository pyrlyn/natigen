plugins {
    id("natigen.native")
}

// Only the clang-c headers are needed at build time; libclang itself is opened at runtime.
val llvmConfigIncludeDir: Provider<String> = providers.exec {
    commandLine("llvm-config", "--includedir")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim() }.filter { it.isNotEmpty() }

val packageManagerIncludeDirs = listOf("/opt/homebrew/opt/llvm/include", "/usr/local/opt/llvm/include") +
    (file("/usr/lib").listFiles { f -> f.name.startsWith("llvm-") }?.sortedDescending()?.map { "$it/include" } ?: emptyList())

val llvmIncludeDir: Provider<String> = providers.gradleProperty("natigen.llvmIncludeDir")
    .orElse(providers.environmentVariable("LLVM_INCLUDE_DIR"))
    .orElse(llvmConfigIncludeDir)
    .orElse(provider { packageManagerIncludeDirs.firstOrNull { file("$it/clang-c/Index.h").exists() } })

kotlin {
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        compilations.getByName("main").cinterops.create("libclang") {
            definitionFile.set(project.file("src/nativeInterop/cinterop/libclang.def"))
            compilerOpts("-I${llvmIncludeDir.orNull ?: error("clang-c headers not found: set LLVM_INCLUDE_DIR")}")
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            implementation(libs.kotlinx.io.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
