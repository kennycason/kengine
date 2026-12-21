plugins {
    alias(libs.plugins.kotlinMultiplatform)
    id("kengine.packaging") apply false
}

version = providers.gradleProperty("kengine.setup.version").getOrElse("0.1.0")

repositories { mavenCentral() }

kotlin {
    jvm()
    sourceSets.commonTest.dependencies { implementation(kotlin("test")) }

    if (KengineHostTarget.name == "macosArm64") {
        macosArm64 {
            binaries.executable {
                entryPoint = "main"
                val ttf = providers.gradleProperty("kengine.setup.ttf").orNull
                if (ttf != null) {
                    // Release ZIPs link the vendored font library. Setup uses no image codecs.
                    linkTaskProvider.configure { inputs.file(ttf) }
                    linkerOpts(PlatformConfig.libPathOpts + listOf("-lSDL3", ttf) + PlatformConfig.macFrameworks)
                } else {
                    linkerOpts(PlatformConfig.sharedLibLinkerOpts("SDL3", "SDL3_image", "SDL3_ttf"))
                }
            }
        }
        sourceSets.getByName("macosArm64Main").dependencies {
            implementation(project(":kengine"))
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
    tasks.register("run") {
        group = "application"
        description = "Open Kengine Setup on Apple Silicon."
        dependsOn("runDebugExecutableMacosArm64")
    }
}
