pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.minecraftforge.net")
        maven("https://maven.neoforged.net/releases")
        // Loom (the fabric toolchain) publishes its plugin markers here.
        maven("https://maven.fabricmc.net/")
    }
}

plugins {
    // Toolchain provisioning: the build's java.toolchain may target a level the
    // runner does not have installed (a 1.20.1 target compiles at release 17
    // while setup-java installs 21 everywhere) - foojay downloads it on demand
    // instead of failing. Inert when the toolchain is already present.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    // 0.10.x requires a Java 25 Gradle daemon; 0.9.8 is the latest line that
    // runs on Java 21 (both need Gradle 9+ - this tree is on Gradle 9).
    id("dev.kikugie.stonecutter") version "0.9.8"
}

stonecutter {
    create(rootProject) {
        // One node per loader x Minecraft version; the node name is
        // "<mc>-<loader>" and the version used by version predicates is the
        // Minecraft version alone. This tree carries a single node on
        // purpose: the mod's dependencies (DragonMineZ, GeckoLib, DMZ
        // Sparking) ship for Forge 1.20.1 only, so there is nothing else to
        // build yet - add a versions/<node>/gradle.properties, a node line
        // here and (for a new loader) a build.<loader>.gradle when that
        // changes.
        version("1.20.1-forge", "1.20.1").buildscript = "build.forge.gradle"
        vcsVersion = "1.20.1-forge"
    }
}

// Keep in sync with mod_id in gradle.properties. The per-target jar name is
// <mod_id>-<loader>-<mc_version>-<version> (built in the node build scripts);
// rootProject.name stays the plain mod id.
rootProject.name = "dmzlivingworld"
