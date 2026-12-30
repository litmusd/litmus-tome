plugins {
    alias(libs.plugins.fabric.loom)
}

base {
    archivesName.set("litmus-tome-fabric")
}

repositories {
    maven("https://api.modrinth.com/maven") {
        name = "Modrinth"
    }
    mavenCentral()
}

dependencies {
    minecraft(libs.minecraft)
    mappings(loom.officialMojangMappings())
    modImplementation(libs.fabric.loader)
    modImplementation(libs.fabric.api)

    implementation(project(":core"))
    implementation(project(":storage-postgres"))
    include(project(":storage-postgres"))
    include("org.postgresql:postgresql:42.7.8")
    include("com.zaxxer:HikariCP:5.1.0")
    include(project(":core"))

    // Optional at runtime: the mod must load and stay usable without Carpet installed.
    modCompileOnly(libs.carpet)
    if (!providers.gradleProperty("withoutCarpet").isPresent) modRuntimeOnly(libs.carpet)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

loom {
    splitEnvironmentSourceSets()

    mods {
        create("litmus_tome") {
            sourceSet(sourceSets.main.get())
            sourceSet(sourceSets.getByName("client"))
        }
    }
}

tasks.processResources {
    val props =
        mapOf(
            "version" to project.version.toString(),
            "minecraft_version" to libs.versions.minecraft.get(),
            "loader_version" to libs.versions.fabric.loader.get(),
        )
    inputs.properties(props)

    filesMatching("fabric.mod.json") {
        expand(props)
    }
}

tasks.jar {
    from(rootProject.file("LICENSE")) {
        rename { "${it}_${base.archivesName.get()}" }
    }
}

tasks.test {
    useJUnitPlatform()
}

// Exercise client-only algorithms without putting client classes on the server classpath.
sourceSets.test {
    compileClasspath += sourceSets["client"].output
    runtimeClasspath += sourceSets["client"].output
}
