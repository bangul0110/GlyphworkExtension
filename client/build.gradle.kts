plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.fabric.loom)
}

kotlin {
    jvmToolchain(25)
}

loom {
    splitEnvironmentSourceSets()
    mods {
        register("glyphworkextension") {
            sourceSet(sourceSets.main.get())
            sourceSet(sourceSets["client"])
        }
    }
}

dependencies {
    minecraft(libs.minecraft)
    implementation(libs.fabric.loader)
    implementation(libs.fabric.api)
    implementation(libs.fabric.kotlin)
    implementation(project(":common"))
    include(project(":common"))
}

tasks.processResources {
    val metadata = mapOf(
        "version" to project.version,
        "minecraft" to libs.versions.minecraft.get(),
        "loader" to libs.versions.fabric.loader.get(),
        "fabricApi" to libs.versions.fabric.api.get(),
        "fabricKotlin" to libs.versions.fabric.kotlin.get(),
    )
    inputs.properties(metadata)
    filesMatching("fabric.mod.json") {
        expand(metadata)
    }
}

tasks.jar {
    archiveBaseName.set("GlyphworkExtension-client")
    from(rootProject.layout.projectDirectory.file("LICENSE"))
}
