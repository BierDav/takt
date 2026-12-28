import java.security.MessageDigest
plugins {
    kotlin("jvm")
    application
}
application { mainClass = "at.quickme.takt.ServerKt" }
dependencies {
    implementation("io.ktor:ktor-server-cio-jvm:3.6.3")
    implementation("org.postgresql:postgresql:42.7.15")
    implementation("com.zaxxer:HikariCP:7.1.0")
    implementation("org.slf4j:slf4j-simple:2.0.17")
}

// A small, reproducible deployment bundle for the private platform repository.
tasks.register("bundle") {
    dependsOn("installDist")
    val libs = configurations.runtimeClasspath
    val target = layout.buildDirectory.file("maven.lock")
    inputs.files(libs)
    outputs.file(target)
    doLast {
        val lines = libs.get().resolvedConfiguration.resolvedArtifacts.map {
            val name = it.moduleVersion.id
            val path = "${name.group.replace('.', '/')}/${name.name}/${name.version}/${it.file.name}"
            val sha = MessageDigest.getInstance("SHA-256").digest(it.file.readBytes()).toHexString()
            "$sha  $path"
        }
        target.get().asFile.writeText(lines.sorted().joinToString("\n", postfix = "\n"))
    }
}
