# Kengine Kotlin Fork

Local tooling for Kengine's own [Kotlin/Native compiler fork](https://github.com/kennycason/kengine-kotlin). The unified `kengine/consoles` branch supports Nintendo Switch (`switch_arm64`) and Nintendo 64 (`n64_mips32`); preserve both targets when upgrading upstream Kotlin.

The Kotlin source checkout is intentionally not vendored into this repository. Kotlin is large, has its own Gradle lifecycle, and needs to be updated independently. The shared checkout is a sibling directory:

```text
../kengine-kotlin
```

## Bootstrap the Fork

For console development, clone the existing fork with both targets:

```bash
git clone --branch kengine/consoles git@github.com:kennycason/kengine-kotlin.git ../kengine-kotlin
```

Configure `kengine-kotlin/local.properties` with the shared checkout and distribution:

```properties
kengine.kotlin.repo=/path/to/kengine-kotlin
kengine.kotlin.branch=kengine/consoles
kengine.switch.kotlinNativeHome=/path/to/kengine-kotlin/kotlin-native/dist
kengine.switch.kotlinTarget=switch_arm64
kengine.n64.kotlinRepo=/path/to/kengine-kotlin
kengine.n64.kotlinNativeHome=/path/to/kengine-kotlin/kotlin-native/dist
kengine.n64.kotlinTarget=n64_mips32
```

The older bootstrap scripts below create fresh target-development branches from stock JetBrains Kotlin. They do not install the console patches from the maintained fork; use the clone command above for the existing Switch and N64 backends.

To start a fresh Switch experiment from the Kotlin version pinned by Kengine:

```bash
./kengine-kotlin/setup-kotlin-fork.sh
```

Unattended:

```bash
./kengine-kotlin/setup-kotlin-fork.sh --yes
```

With a personal fork remote:

```bash
./kengine-kotlin/setup-kotlin-fork.sh --fork-url git@github.com:<you>/kotlin.git
```

The script writes `kengine-kotlin/local.properties`, which is ignored by Git.

## Build Kotlin/Native

Build the local Kotlin/Native distribution from the fork:

Console runtime builds require devkitA64 under `/opt/devkitpro/devkitA64` for Switch and a prepared libdragon sysroot under `~/.konan/dependencies/n64-libdragon-toolchain` for N64. The N64 configuration uses GCC 14.4.0 headers, the console compatibility headers under `mips64-elf/include/n64_stubs`, and MIPS II/O32 code generation.

```bash
./kengine-kotlin/build-kotlin-native-dist.sh
```

This runs the upstream Kotlin compiler-dist task and refreshes both console runtimes in the local dist:

```bash
./gradlew -Pkotlin.native.enabled=true :kotlin-native:distCompiler
./gradlew -Pkotlin.native.enabled=true :kotlin-native:switch_arm64CrossDistRuntime
./gradlew -Pkotlin.native.enabled=true :kotlin-native:n64_mips32CrossDistRuntime
```

Upstream Kotlin disables Native by default. The helper explicitly enables it with `-Pkotlin.native.enabled=true`; otherwise a checkout using that default will report that project `:kotlin-native` does not exist.
The helper first builds `:native:kotlin-native-utils:jar` with Native disabled, then publishes a tiny fork-local bootstrap override under `build/kengine-bootstrap-overrides/repo`. This avoids configuring Native with the stock target registry before the forked registry exists. Subsequent Native builds use the override while generating runtime and stdlib artifacts. Because that local jar intentionally has the upstream bootstrap coordinate with forked contents, the helper disables Gradle dependency verification for these fork-local builds.
The fork builds its Native standard library with the newly built console compiler so its manifest can include both console targets. Upstream bootstrap compiler version pins remain unchanged.
On macOS, the helper uses the selected local Xcode with `-Pkotlin.native.internalServer.wholeXcode=false` instead of requiring JetBrains' internally provisioned Xcode build. Select the installation with `xcode-select` or `DEVELOPER_DIR`.
The full upstream `:kotlin-native:dist` task is not required for this prototype and may fail in unrelated host cache generation, so the helper intentionally uses the smaller path above.

The helper verifies that the resulting compiler matches Kengine's pinned Kotlin version and lists each console target whose runtime was requested. A fork build may report a suffix such as `2.5.0-SNAPSHOT` for the `2.5.0` upstream base. Failed validation leaves `local.properties` unchanged.

After a successful build, the helper updates both console compiler paths in `local.properties`, preserves unrelated local settings, and selects each console target when the compiler lists it. For example:

```properties
kengine.switch.kotlinTarget=switch_arm64
kengine.n64.kotlinTarget=n64_mips32
```

## Use It from kengine-nintendo-switch

Inspect the configured compiler:

```bash
./gradlew -Pkengine.enableNintendoSwitch=true :kengine-nintendo-switch:switchToolchainInfo
```

Compile the demo Kotlin static library with the configured local compiler:

```bash
./gradlew -Pkengine.enableNintendoSwitch=true :kengine-nintendo-switch:compileNintendoSwitchDemoKotlinStatic
```

The maintained fork provides `switch_arm64` and `n64_mips32`. Stock Kotlin does not provide these targets.

Enabled Switch and N64 tasks invoke the fork's `kotlinc-native` and `cinterop` directly. Other modules use the published Kotlin Gradle plugin pinned in `gradle/libs.versions.toml`. Keep that pin, the buildSrc Kotlin Gradle plugin dependencies, and the fork's upstream base aligned; upstream compiler bootstrap versions are separate build requirements.

## Gradle Helper Tasks

The support module is included in the main Gradle build:

```bash
./gradlew :kengine-kotlin:kotlinForkInfo
./gradlew :kengine-kotlin:setupKotlinFork
./gradlew :kengine-kotlin:buildKotlinNativeDist
./gradlew -Pkengine.enableNintendoSwitch=true :kengine-nintendo-switch:switchToolchainInfo
./gradlew -Pkengine.enableNintendoSwitch=true :kengine-nintendo-switch:validateSwitchKotlinToolchain
./gradlew -Pkengine.enableNintendoSwitch=true :kengine-nintendo-switch:compileNintendoSwitchDemoKotlinStatic
```

## Why Not a Submodule?

A Git submodule would make every kengine checkout aware of a very large compiler repository and would still need local branches/remotes for rebasing. Keeping Kotlin as a sibling checkout gives us the same reproducibility with less repository friction.
