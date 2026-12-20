# Kotlin compiler fork

Kengine maintains its own Kotlin/Native compiler fork at
https://github.com/kennycason/kengine-kotlin, normally checked out beside this
repository as `../kengine-kotlin` on `kengine/consoles`.

The unified fork provides Nintendo Switch (`switch_arm64`) and Nintendo 64
(`n64_mips32`) support. Preserve both targets when upgrading upstream Kotlin.
The `kengine-kotlin/` directory inside this repository contains helper tooling,
not the compiler sources. Machine-local compiler paths and target overrides live
in `kengine-kotlin/local.properties`.

Desktop builds use the published Kotlin Gradle plugin. Enabled console tasks
invoke the fork's `kotlinc-native` and `cinterop` directly. Keep the Kotlin version
in `gradle/libs.versions.toml`, the buildSrc Kotlin Gradle plugin dependencies, and
the fork's upstream base aligned. Kotlin's compiler bootstrap version is an
upstream build requirement and is separate from the version being built.
