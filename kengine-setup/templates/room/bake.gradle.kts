val jvmMain = kotlin.targets.getByName("jvm").compilations.getByName("main")
val worldHeader = layout.buildDirectory.file("generated/n64/kengine_n64_world_mesh.h")
val roomPack = layout.buildDirectory.file("generated/n64/rooms.bin")
tasks.register<JavaExec>("bakeRoom") {
    group = "n64"
    classpath(jvmMain.output.allOutputs, jvmMain.runtimeDependencyFiles)
    mainClass.set("firstframe.BakeRoomKt")
    outputs.files(worldHeader, roomPack)
    args(worldHeader.get().asFile.absolutePath, roomPack.get().asFile.absolutePath)
}
