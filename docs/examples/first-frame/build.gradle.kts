plugins { kotlin("multiplatform") version "2.5.0" }
repositories { mavenCentral() }
kotlin {
    jvm()
    macosArm64 {
        binaries.executable {
            entryPoint = "main"
            linkerOpts("-L/opt/homebrew/lib", "-lSDL3", "-lSDL3_image", "-lSDL3_ttf", "-Wl,-rpath,/opt/homebrew/lib")
        }
    }
    sourceSets {
        commonMain.dependencies { implementation("local.kengine:kengine-core:dev") }
        commonTest.dependencies { implementation(kotlin("test")) }
        macosArm64Main.dependencies { implementation("local.kengine:kengine:dev") }
    }
}
