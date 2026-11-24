import java.io.File

plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.spring") version "2.4.21"
    id("org.springframework.boot") version "4.1.1"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "kr.rainroute"
version = "0.1.0"

if (System.getProperty("os.name").startsWith("Windows") && projectDir.absolutePath.any { it.code >= 128 }) {
    layout.buildDirectory.set(file(providers.environmentVariable("RAINROUTE_BUILD_DIR").getOrElse(
        File(System.getProperty("java.io.tmpdir"), "rainroute-backend-" + Integer.toHexString(projectDir.absolutePath.hashCode())).absolutePath
    )))
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        javaParameters.set(true)
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xemit-jvm-type-annotations")
    }
}

repositories { mavenCentral() }

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("tools.jackson.module:jackson-module-kotlin")
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test { useJUnitPlatform() }

tasks.register<JavaExec>("radarBacktest") {
    group = "verification"
    description = "Compare rain motion models against archived HSR observations."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("kr.rainroute.radar.RadarBacktest")
}

dependencyLocking { lockAllConfigurations() }
