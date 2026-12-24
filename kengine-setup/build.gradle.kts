plugins {
    alias(libs.plugins.kotlinMultiplatform)
    id("kengine.packaging") apply false
}

version = providers.gradleProperty("kengine.setup.version").getOrElse("0.1.0")

repositories { mavenCentral() }

kotlin {
    jvm()
    sourceSets.commonTest.dependencies { implementation(kotlin("test")) }

    val desktop = when (KengineHostTarget.name) {
        "macosArm64" -> macosArm64()
        "linuxX64" -> linuxX64()
        "mingwX64" -> mingwX64()
        else -> null
    }
    if (desktop != null) {
        desktop.binaries.executable {
            entryPoint = "main"
            val ttf = providers.gradleProperty("kengine.setup.ttf").orNull
            if (desktop.name == "macosArm64" && ttf != null) {
                // Release ZIPs link the vendored font library. Setup uses no image codecs.
                linkTaskProvider.configure { inputs.file(ttf) }
                linkerOpts(PlatformConfig.libPathOpts + listOf("-lSDL3", ttf) + PlatformConfig.macFrameworks)
            } else if (desktop.name == "mingwX64") {
                linkerOpts(PlatformConfig.sharedLibLinkerOpts("SDL3", "SDL3_ttf"))
            } else {
                // Keep unused libraries (notably SDL_image) out of the Debian runtime dependencies.
                if (desktop.name == "linuxX64") linkerOpts("-Wl,--as-needed")
                linkerOpts(PlatformConfig.sharedLibLinkerOpts("SDL3", "SDL3_image", "SDL3_ttf"))
            }
        }
        sourceSets.getByName("${desktop.name}Main") {
            kotlin.srcDir("src/nativeMain/kotlin")
            if (desktop.name != "mingwX64") kotlin.srcDir("src/unixMain/kotlin")
            dependencies { implementation(project(":kengine")) }
        }
        tasks.register("run") {
            group = "application"
            description = "Open Kengine Setup."
            dependsOn("runDebugExecutable${KengineHostTarget.taskSuffix}")
        }
    }
}

tasks.named<Test>("jvmTest") {
    inputs.dir("templates")
    inputs.dir(rootProject.file("docs/examples/first-frame/src"))
    inputs.files(rootProject.fileTree("docs/examples/first-frame") {
        include("*.kts", ".gitignore")
    }, rootProject.file("gradle/libs.versions.toml"))
}

if (KengineHostTarget.name == "macosArm64") {
    apply(plugin = "kengine.packaging")
}
