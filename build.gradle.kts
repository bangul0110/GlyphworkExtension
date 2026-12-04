plugins {
    base
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.fabric.loom) apply false
}

allprojects {
    group = "io.github.glyphworkextension"
    version = "0.1.0-SNAPSHOT"
}

tasks.named("build") {
    dependsOn(":common:build", ":server:build", ":client:build")
}
