plugins {
    alias(libs.plugins.kotlinMultiplatform)
    id("kengine.n64-game")
}

kotlin {
    jvm()
    if (KengineHostTarget.name == "macosArm64") {
        macosArm64 {
            binaries.executable {
                entryPoint = "northgate.main"
                linkerOpts(PlatformConfig.sharedLibLinkerOpts("SDL3", "SDL3_image", "SDL3_ttf"))
            }
        }
        sourceSets.getByName("macosArm64Main").dependencies { implementation(project(":kengine")) }
    }
    sourceSets {
        commonMain.dependencies { implementation(project(":kengine-core")) }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}

val jvmMain = kotlin.targets.getByName("jvm").compilations.getByName("main")
val header = layout.buildDirectory.file("generated/n64/kengine_n64_world_mesh.h")
val pack = layout.buildDirectory.file("generated/n64/rooms.bin")
val bakeWorld = tasks.register<JavaExec>("bakeWorld") {
    group = "n64"
    classpath(jvmMain.output.allOutputs, jvmMain.runtimeDependencyFiles)
    mainClass.set("northgate.BakeWorldKt")
    val sunwing = layout.projectDirectory.file("assets/sunwing.glb")
    inputs.file(sunwing)
    outputs.files(header, pack)
    args(header.get().asFile.absolutePath, pack.get().asFile.absolutePath, sunwing.asFile.absolutePath)
}

val replay = providers.gradleProperty("northGate.replay").orNull == "true"
kengineN64 {
    artifactBaseName.set(if (replay) "north-gate-replay" else "north-gate-ii")
    displayName.set(if (replay) "Gate II Replay" else "North Gate II")
    mainClass.set(if (replay) "northgate.GateReplay" else "northgate.NorthGate")
    worldMeshHeader.set(bakeWorld.map { header.get() })
    worldRoomPack.set(bakeWorld.map { pack.get() })
}
