plugins {
    id("net.sf.robocode.java-conventions")
    `java-library`
}

dependencies {
    implementation(project(":robocode.api"))
    implementation(libs.picocontainer)

    testImplementation(testLibs.junit.jupiter)
    testRuntimeOnly(testLibs.junit.platform.launcher)
}

description = "Robocode Core"

java {
    withJavadocJar()
    withSourcesJar()
}

tasks {
    processResources {
        // Read by VersionManager. It is put in the package, so it cannot be mixed up with a VERSION file of another jar
        from("../VERSION") {
            into("net/sf/robocode/version")
        }
    }

    javadoc {
        source = sourceSets["main"].java
        include("net/sf/robocode/core/Module.java")
    }
}