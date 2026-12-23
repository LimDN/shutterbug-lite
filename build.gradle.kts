plugins {
    java
}

group = "dev.keri"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

// Built against the oldest API the jar claims to support, so 26.3 and 26.4 both take it.
// Override with -PpaperApi=io.papermc.paper:paper-api:26.4.1.build.83-alpha to compile against newer.
val paperApi = (findProperty("paperApi") as String?) ?: "io.papermc.paper:paper-api:26.3.build.277-stable"
val apiVersion = (findProperty("apiVersion") as String?) ?: "26.3"

dependencies {
    compileOnly(paperApi)
    testImplementation(paperApi)
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
    }
    processResources {
        inputs.property("version", project.version)
        inputs.property("apiVersion", apiVersion)
        filesMatching("plugin.yml") {
            expand("version" to project.version.toString(), "apiVersion" to apiVersion)
        }
    }
    test {
        useJUnitPlatform()
        systemProperty("java.awt.headless", "true")
        testLogging {
            events("passed", "failed", "skipped")
        }
    }
    jar {
        archiveBaseName.set("Shutterbug")
    }
}
