package io.github.pyrlyn.natigen.clang

import io.github.pyrlyn.natigen.discovery.CompilerFlags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SysrootResolverTest {
    private val macHost = HostPlatform(HostOs.MACOS, "aarch64")
    private val linuxHost = HostPlatform(HostOs.LINUX, "x86_64")
    private val sdks = mapOf(
        "macosx" to "/Xcode/MacOSX.sdk",
        "iphoneos" to "/Xcode/iPhoneOS.sdk",
        "iphonesimulator" to "/Xcode/iPhoneSimulator.sdk",
    )
    private val konan = "/home/u/.konan/dependencies"
    private val files = FakeFileSystem(
        setOf(
            "/sdk/usr/include/stdio.h",
            "$konan/x86_64-unknown-linux-gnu-gcc-8.3.0-glibc-2.19-kernel-4.9-2/x86_64-unknown-linux-gnu/sysroot/usr/include/stdio.h",
            "$konan/aarch64-unknown-linux-gnu-gcc-8.3.0-glibc-2.25-kernel-4.9-2/aarch64-unknown-linux-gnu/sysroot/usr/include/stdio.h",
        ),
    )

    private fun resolver(host: HostPlatform, env: Map<String, String> = mapOf("HOME" to "/home/u")) = SysrootResolver(
        host = host,
        environment = { env[it] },
        isDirectory = { it in files.directories },
        listDirectory = files::list,
        xcrunSdkPath = { sdks[it] },
    )

    private fun resolve(host: HostPlatform, target: String?, flags: List<String> = emptyList(), explicit: String? = null, env: Map<String, String>? = null) =
        (if (env == null) resolver(host) else resolver(host, env)).resolve(explicit, CompilerFlags(flags), target)

    @Test
    fun explicitSysrootWinsAndMustExist() {
        assertEquals(Sysroot("/sdk", "--sysroot"), resolve(macHost, "arm64-apple-ios17.0", explicit = "/sdk"))
        val error = assertFailsWith<SysrootException> { resolve(macHost, null, explicit = "/nowhere") }
        assertTrue("/nowhere" in error.message.orEmpty())
    }

    @Test
    fun isysrootInTheFlagsComesNext() {
        assertEquals("/flags-sdk", resolve(macHost, null, listOf("-isysroot", "/flags-sdk")).path)
    }

    @Test
    fun macOsHostUsesTheSdkOfTheTarget() {
        assertEquals(Sysroot("/Xcode/MacOSX.sdk", "xcrun --sdk macosx"), resolve(macHost, null))
        assertEquals("/Xcode/iPhoneOS.sdk", resolve(macHost, "arm64-apple-ios17.0").path)
        assertEquals("/Xcode/iPhoneSimulator.sdk", resolve(macHost, "arm64-apple-ios17.0-simulator").path)
        assertEquals("/Xcode/MacOSX.sdk", resolve(macHost, null, listOf("--target=x86_64-apple-macos14")).path)
    }

    @Test
    fun sdkrootOverridesXcrun() {
        assertEquals(Sysroot("/env/sdk", "SDKROOT"), resolve(macHost, null, env = mapOf("SDKROOT" to "/env/sdk")))
    }

    @Test
    fun aMissingSdkIsAWarningWithAFix() {
        val sysroot = resolve(macHost, "arm64-apple-watchos10")
        assertNull(sysroot.path)
        assertTrue("watchos" in sysroot.warning.orEmpty() && "xcode-select --install" in sysroot.warning.orEmpty(), sysroot.warning)
        assertNotNull(resolve(linuxHost, "arm64-apple-macos14").warning, "Apple SDKs exist only on macOS")
    }

    @Test
    fun linuxHostParsesItsOwnTargetWithHostHeaders() {
        assertEquals(Sysroot(null, "host headers"), resolve(linuxHost, null))
        assertEquals(Sysroot(null, "host headers"), resolve(linuxHost, "x86_64-unknown-linux-gnu"))
    }

    @Test
    fun anotherLinuxTargetUsesTheKotlinNativeSysroot() {
        val arm = resolve(linuxHost, "aarch64-unknown-linux-gnu")
        assertEquals("$konan/aarch64-unknown-linux-gnu-gcc-8.3.0-glibc-2.25-kernel-4.9-2/aarch64-unknown-linux-gnu/sysroot", arm.path)
        val fromMac = resolve(macHost, "x86_64-unknown-linux-gnu")
        assertEquals("Kotlin/Native sysroot for x86_64-unknown-linux-gnu", fromMac.source)
        val custom = resolve(linuxHost, "aarch64-linux-gnu", env = mapOf("KONAN_DATA_DIR" to "/nowhere"))
        assertNull(custom.path)
        assertTrue("--sysroot" in custom.warning.orEmpty(), custom.warning)
    }

    @Test
    fun triplesAreReadForArchOsAndSimulator() {
        assertEquals(TargetTriple("aarch64", TargetTriple.TargetOs.IOS, simulator = true), TargetTriple.parse("arm64-apple-ios17.0-simulator"))
        assertEquals(TargetTriple.TargetOs.WINDOWS, TargetTriple.parse("x86_64-w64-mingw32").os)
        assertEquals(TargetTriple.TargetOs.WINDOWS, TargetTriple.parse("x86_64-pc-windows-msvc").os)
        assertEquals(TargetTriple.TargetOs.ANDROID, TargetTriple.parse("aarch64-linux-android21").os)
        assertEquals(TargetTriple.TargetOs.MACOS, TargetTriple.parse("arm64-apple-darwin23").os)
    }
}
