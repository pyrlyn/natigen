// CI workflows for natigen. Edit this file, then run ci/generate.sh; the YAML is generated.
package ci

import (
	"list"
	"strings"
)

_llvmMajor: "18"

_checkout: {uses: "actions/checkout@v7"}
_mise:     {uses: "jdx/mise-action@v5"}

// The tag workflow must build the tagged commit, and VERSION must name that tag.
_tagGuard: {
	name: "Refuse a release build that is not the tagged commit"
	"if": "github.ref_type == 'tag'"
	run:  "packaging/verify-tag.sh"
}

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

_aptLibraries: {
	name: "Install end-to-end libraries"
	run:  "sudo apt-get install -y --no-install-recommends zlib1g-dev libsqlite3-dev libcurl4-openssl-dev"
}

_linuxLlvmEnv: {
	LLVM_INCLUDE_DIR: "/usr/lib/llvm-\(_llvmMajor)/include"
	LIBCLANG_PATH:    "/usr/lib/llvm-\(_llvmMajor)/lib"
}

// Test executables of every module that has tests, for the cross-compiled linuxArm64 job.
_testModules: ["core", "clang", "backend-def", "backend-jvm", "cli"]

_triples: ["aarch64-apple-darwin", "x86_64-unknown-linux-gnu", "aarch64-unknown-linux-gnu"]

// Link tasks read -Pnatigen.version so the binary's --version is the VERSION file (the tag, on a release).
_link: {
	macos:      "version=$(tr -d '[:space:]' < VERSION) && gradle :cli:linkReleaseExecutableMacosArm64 -Pnatigen.version=\"$version\" --console=plain"
	linuxBoth:  "version=$(tr -d '[:space:]' < VERSION) && gradle :cli:linkReleaseExecutableLinuxX64 :cli:linkReleaseExecutableLinuxArm64 " + strings.Join([for m in _testModules {":\(m):linkDebugTestLinuxArm64"}], " ") + " -Pnatigen.version=\"$version\" --console=plain"
}

_attest: {
	name: "Attest the release archive"
	"if": "github.ref_type == 'tag'"
	uses: "actions/attest-build-provenance@v4"
	with: "subject-path": "dist/*.tar.gz"
}

_uploadArchive: {
	uses: "actions/upload-artifact@v7"
	with: path: """
		dist/*.tar.gz
		dist/SHA256SUMS
		dist/VERSION
		"""
}

// Read by ci/generate.sh: one YAML file per workflow.
names: strings.Join([for name, _ in workflows {name}], "\n")

// Shared by CI and the tag release. The release workflow adds permissions and the publish job.
_jobs: {
	workflows: {
		name:      "Generated workflows are up to date"
		"runs-on": "ubuntu-24.04"
		steps: [
			_checkout,
			_tagGuard,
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
			_tagGuard,
			_mise,
			_cache,
			{name: "Install LLVM \(_llvmMajor)", run: "brew install llvm@\(_llvmMajor)"},
			{name: "Build and test", run: "gradle build macosArm64Test :e2e:macosArm64Test --console=plain"},
			{name: "Build release binary", run: _link.macos},
			{name: "Package and smoke-test the macOS archive", run: "packaging/ci-smoke.sh aarch64-apple-darwin cli/build/bin/macosArm64/releaseExecutable/natigen.kexe"},
			_attest,
			_uploadArchive & {with: name: "release-aarch64-apple-darwin"},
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
			_tagGuard,
			_mise,
			_cache,
			_aptLibclang,
			_aptLibraries,
			{name: "Build and test", run: "gradle build linuxX64Test :e2e:linuxX64Test --console=plain"},
			{
				// The arm64 binary is not executed here. The linux-arm64 job is the runtime pass.
				name: "Cross-build linuxArm64 binaries"
				run:  _link.linuxBoth
			},
			{name: "Package and smoke-test the Linux x64 archive", run: "packaging/ci-smoke.sh x86_64-unknown-linux-gnu cli/build/bin/linuxX64/releaseExecutable/natigen.kexe"},
			_attest,
			_uploadArchive & {with: name: "release-x86_64-unknown-linux-gnu"},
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
			_tagGuard,
			_aptLibclang,
			_aptLibraries,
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
				name: "Package and smoke-test the Linux arm64 archive on this machine"
				run:  "packaging/ci-smoke.sh aarch64-unknown-linux-gnu cli/build/bin/linuxArm64/releaseExecutable/natigen.kexe"
			},
			_attest,
			_uploadArchive & {with: name: "release-aarch64-unknown-linux-gnu"},
		]
	}
}

_publishSteps: list.Concat([
	[_checkout],
	[{name: "Refuse a release build that is not the tagged commit", run: "packaging/verify-tag.sh"}],
	[for triple in _triples {
		uses: "actions/download-artifact@v8"
		with: {
			name: "release-\(triple)"
			path: "dist/parts/\(triple)"
		}
	}],
	[{
		name: "Publish only after checksums and attestations verify"
		env: {
			NATIGEN_PUBLISH: "1"
			// gh reads GH_TOKEN only. Actions injects the same credential as GITHUB_TOKEN.
			GH_TOKEN: "${{ github.token }}"
		}
		run: "packaging/publish.sh"
	}],
])

workflows: {
	ci: {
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
		jobs: _jobs
	}
	release: {
		name: "Release"
		on: push: tags: ["v*"]
		permissions: {
			contents:     "write"
			"id-token":   "write"
			attestations: "write"
		}
		concurrency: {
			group:                "release-${{ github.ref }}"
			"cancel-in-progress": false
		}
		jobs: _jobs & {
			publish: {
				name:      "Publish the GitHub release"
				needs:     ["workflows", "macos", "linux-x64", "linux-arm64"]
				"runs-on": "ubuntu-24.04"
				steps:     _publishSteps
			}
		}
	}
}
