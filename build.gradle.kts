plugins {
    java
    id("org.springframework.boot") version "4.2.1"
}

group = "dev.relay"
version = "0.1.0-SNAPSHOT"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories { mavenCentral() }

dependencies {
    implementation(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-websocket")
    implementation("org.xerial:sqlite-jdbc:3.55.0.0")
    implementation("org.jetbrains.pty4j:pty4j:0.14.0")
    testImplementation(enforcedPlatform("org.junit:junit-bom:5.14.5"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

dependencyLocking { lockAllConfigurations() }

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    systemProperty("java.io.tmpdir", layout.buildDirectory.dir("test-tmp").get().asFile)
    doFirst { layout.buildDirectory.dir("test-tmp").get().asFile.mkdirs() }
}

tasks.processResources {
    from(layout.projectDirectory.dir("frontend/dist")) { into("static") }
}

tasks.bootJar {
    archiveFileName.set("relay.jar")
    doFirst {
        check(file("frontend/dist/index.html").isFile) { "Run npm --prefix frontend run build before bootJar" }
    }
}
