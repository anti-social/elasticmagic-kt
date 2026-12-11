// Each source file in this project must NOT compile.
// Use `check.sh` to verify that every file fails with an expected error.
// A single file can be compiled with: ../gradlew compileKotlin -PcheckFile=<file name>

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.0.21"
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("dev.evo.elasticmagic:elasticmagic")
}

val checkFile = providers.gradleProperty("checkFile").orNull
if (checkFile != null) {
    sourceSets.main {
        kotlin.include("**/$checkFile")
    }
}
