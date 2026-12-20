plugins {
    alias(libs.plugins.kotlinMultiplatform)
    id("kengine.packaging") apply false
}

version = "0.1.0"

repositories { mavenCentral() }

kotlin {
    jvm()
    sourceSets.commonTest.dependencies { implementation(kotlin("test")) }

    if (KengineHostTarget.name == "macosArm64") {
        macosArm64 {
            binaries.executable {
                entryPoint = "main"
                linkerOpts(PlatformConfig.sharedLibLinkerOpts("SDL3", "SDL3_image", "SDL3_ttf"))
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
