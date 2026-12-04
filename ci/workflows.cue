// CI workflows for natigen. Edit this file, then run ci/generate.sh; the YAML is generated.
package ci

import (
	"list"
	"strings"
)

_llvmMajor: "18"

_checkout: {uses: "actions/checkout@v7"}
_mise:     {uses: "jdx/mise-action@v5"}

// Kotlin/Native downloads its compiler and toolchains into ~/.konan; Gradle caches dependencies.
_cache: {
	uses: "actions/cache@v6"
	with: {
		path: """
			~/.konan
			~/.gradle/caches
			~/.gradle/wrapper
			"""
		key:            "${{ runner.os }}-${{ runner.arch }}-gradle-${{ hashFiles('gradle/libs.versions.toml', 'mise.toml', '**/*.gradle.kts') }}"
		"restore-keys": "${{ runner.os }}-${{ runner.arch }}-gradle-"
	}
}

_aptLibclang: {
	name: "Install libclang \(_llvmMajor)"
	run:  "sudo apt-get update && sudo apt-get install -y --no-install-recommends libclang-\(_llvmMajor)-dev"
}

_linuxLlvmEnv: {
	LLVM_INCLUDE_DIR: "/usr/lib/llvm-\(_llvmMajor)/include"
	LIBCLANG_PATH:    "/usr/lib/llvm-\(_llvmMajor)/lib"
}

// Test executables of every module that has tests, for the cross-compiled linuxArm64 job.
_testModules: ["core", "clang", "backend-def", "backend-jvm", "cli"]

// Read by ci/generate.sh: one YAML file per workflow.
names: strings.Join([for name, _ in workflows {name}], "\n")

workflows: ci: {
	name: "CI"
	on: {
		push: branches: ["main"]
		pull_request: {}
	}
	permissions: contents: "read"
	concurrency: {
		group:                "ci-${{ github.ref }}"
		"cancel-in-progress": true
	}
	jobs: {
		workflows: {
			name:      "Generated workflows are up to date"
			"runs-on": "ubuntu-24.04"
			steps: [
				_checkout,
				_mise,
				{name: "Regenerate", run: "ci/generate.sh"},
				{name: "Check for drift", run: "git diff --exit-code .github/workflows"},
			]
		}
		macos: {
			name:      "macOS arm64"
			"runs-on": "macos-15"
			env: {
				LLVM_INCLUDE_DIR: "/opt/homebrew/opt/llvm@\(_llvmMajor)/include"
				LIBCLANG_PATH:    "/opt/homebrew/opt/llvm@\(_llvmMajor)/lib"
			}
			steps: [
				_checkout,
				_mise,
				_cache,
				{name: "Install LLVM \(_llvmMajor)", run: "brew install llvm@\(_llvmMajor)"},
				{name: "Build and test", run: "gradle build macosArm64Test :e2e:macosArm64Test --console=plain"},
				{name: "Build release binary", run: "gradle :cli:linkReleaseExecutableMacosArm64 --console=plain"},
				{
					uses: "actions/upload-artifact@v7"
					with: {
						name: "natigen-macos-arm64"
						path: "cli/build/bin/macosArm64/releaseExecutable/natigen.kexe"
					}
				},
			]
		}
		"linux-x64": {
			name:      "Linux x64 (and linuxArm64 cross-build)"
			"runs-on": "ubuntu-24.04"
			env:       _linuxLlvmEnv
			steps: [
				_checkout,
				_mise,
				_cache,
				_aptLibclang,
				{
					name: "Install end-to-end libraries"
					run:  "sudo apt-get install -y --no-install-recommends zlib1g-dev libsqlite3-dev libcurl4-openssl-dev"
				},
				{name: "Build and test", run: "gradle build linuxX64Test :e2e:linuxX64Test --console=plain"},
				{
					name: "Cross-build linuxArm64 binaries"
					run: "gradle :cli:linkReleaseExecutableLinuxX64 :cli:linkReleaseExecutableLinuxArm64 " +
						"\(strings.Join([for m in _testModules {":\(m):linkDebugTestLinuxArm64"}], " ")) --console=plain"
				},
				{
					uses: "actions/upload-artifact@v7"
					with: {
						name: "natigen-linux-x64"
						path: "cli/build/bin/linuxX64/releaseExecutable/natigen.kexe"
					}
				},
				{
					uses: "actions/upload-artifact@v7"
					with: {
						name: "linux-arm64-binaries"
						path: strings.Join(list.Concat([
							["cli/build/bin/linuxArm64/releaseExecutable/natigen.kexe"],
							[for m in _testModules {"\(m)/build/bin/linuxArm64/debugTest/test.kexe"}],
						]), "\n")
					}
				},
			]
		}
		"linux-arm64": {
			name:      "Linux arm64 (runs the cross-built binaries)"
			"runs-on": "ubuntu-24.04-arm"
			needs:     ["linux-x64"]
			env:       _linuxLlvmEnv & {NATIGEN_FIXTURES: "${{ github.workspace }}/fixtures"}
			steps: [
				_checkout,
				_aptLibclang,
				{
					uses: "actions/download-artifact@v8"
					with: {
						name: "linux-arm64-binaries"
						path: "."
					}
				},
				for m in _testModules {
					name: "Test \(m)"
					run:  "chmod +x \(m)/build/bin/linuxArm64/debugTest/test.kexe && \(m)/build/bin/linuxArm64/debugTest/test.kexe"
				},
				{
					name: "Smoke-test the release binary"
					run: """
						chmod +x cli/build/bin/linuxArm64/releaseExecutable/natigen.kexe
						cli/build/bin/linuxArm64/releaseExecutable/natigen.kexe fixtures/functions/functions.h -o /tmp/functions.def
						cat /tmp/functions.def
						"""
				},
			]
		}
	}
}
