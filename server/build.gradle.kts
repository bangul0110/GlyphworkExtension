plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(25)
}

val glyphworkApi = rootProject.layout.projectDirectory.file(
    "libs/glyphwork-api-${libs.versions.glyphwork.get()}.jar"
)

dependencies {
    implementation(project(":common"))
    compileOnly(libs.canvas.api)
    compileOnly(files(glyphworkApi))
}

tasks.compileKotlin {
    doFirst {
        check(glyphworkApi.asFile.isFile) {
            "Missing ${glyphworkApi.asFile.name}. Download the official Glyphwork API release JAR into libs/."
        }
    }
}

tasks.processResources {
    inputs.property("pluginVersion", project.version)
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
}

tasks.jar {
    archiveBaseName.set("GlyphworkExtension-server")
    from(rootProject.layout.projectDirectory.file("LICENSE"))
    from(configurations.runtimeClasspath.map { classpath ->
        classpath.map { entry -> if (entry.isDirectory) entry else zipTree(entry) }
    })
    exclude("module-info.class", "META-INF/versions/**/module-info.class")
    manifest.attributes("Multi-Release" to "true")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
