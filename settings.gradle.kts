pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/") {
            content { includeGroupByRegex("net\\.fabricmc(\\..*)?") }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://maven.fabricmc.net/") {
            content { includeGroupByRegex("net\\.fabricmc(\\..*)?") }
        }
        maven("https://maven.canvasmc.io/public") {
            content { includeGroupByRegex("io\\.canvasmc(\\..*)?") }
        }
        maven("https://repo.papermc.io/repository/maven-public/") {
            content {
                includeGroupByRegex("io\\.papermc(\\..*)?")
                includeModule("net.md-5", "bungeecord-chat")
            }
        }
        maven("https://libraries.minecraft.net/") {
            content { includeModule("com.mojang", "brigadier") }
        }
    }
}

rootProject.name = "GlyphworkExtension"
include("common", "server", "client")
