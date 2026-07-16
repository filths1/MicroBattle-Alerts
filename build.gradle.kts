plugins {
    id("net.weavemc.gradle") version "1.3.3"
}

group = "com.microbattlealerts"
version = "1.0"

weave {
    configure {
        name = "Micro Battle Alerts"
        modId = "microbattlealerts"
        entryPoints = listOf("com.microbattlealerts.alerts.MicroBattleAlerts")
        mcpMappings()
    }
    version("1.8.9")
}

repositories {
    maven("https://repo.spongepowered.org/maven/")
    // Check available packages at https://gitlab.com/weave-mc/weave/-/packages/
    maven("https://gitlab.com/api/v4/projects/80566527/packages/maven")
}

dependencies {
    implementation("net.weavemc:loader:1.3.3")
    implementation("net.weavemc:internals:1.3.3")
    implementation("net.weavemc.api:api:1.3.3")
    implementation("net.weavemc.api:api-v1_8:1.3.3") // For 1.8 events
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(8)
}

java {
    withSourcesJar()
}
