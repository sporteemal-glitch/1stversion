plugins {
    kotlin("jvm") version "2.1.0"
    application
}

kotlin { jvmToolchain(21) }

sourceSets {
    create("cli") {
        kotlin.srcDir("src/cli/kotlin")
        compileClasspath += sourceSets["main"].output + configurations["runtimeClasspath"]
        runtimeClasspath += output + compileClasspath
    }
}

dependencies {
    // Desktop build of the OpenCV Java API (same org.opencv.* classes as the Android AAR).
    implementation("org.openpnp:opencv:4.9.0-0")
    testImplementation(kotlin("test"))
}

application {
    mainClass.set("kr.putt.cli.RunOnVideoKt")
}

tasks.register<JavaExec>("runVideo") {
    classpath = sourceSets["cli"].runtimeClasspath
    mainClass.set("kr.putt.cli.RunOnVideoKt")
    jvmArgs("-Xmx3g")
}

tasks.register<JavaExec>("runMat") {
    classpath = sourceSets["cli"].runtimeClasspath
    mainClass.set("kr.putt.cli.MatTestKt")
}

tasks.register<JavaExec>("runMatVideo") {
    classpath = sourceSets["cli"].runtimeClasspath
    mainClass.set("kr.putt.cli.MatVideoKt")
    jvmArgs("-Xmx3g")
}
