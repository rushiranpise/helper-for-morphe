import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

val helperVersionName = providers.gradleProperty("helperVersionName")
    .orElse(providers.environmentVariable("HELPER_VERSION_NAME"))
    .get()

version = helperVersionName

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

sourceSets {
    main {
        // Same source parsers and downloader as the Android app.
        kotlin.srcDir("../app/src/shared/kotlin")
    }
}

application {
    mainClass.set("dev.rushi.apkdownloadhelper.desktop.DesktopHelperMainKt")
}

tasks.processResources {
    filesMatching("version.properties") {
        expand("version" to helperVersionName)
    }
}

dependencies {
    implementation("com.google.code.gson:gson:2.13.2")
    implementation("net.dongliu:apk-parser:2.6.10")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")
    implementation("com.squareup.retrofit2:converter-gson:3.0.0")
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("org.jsoup:jsoup:1.22.1")
    implementation("org.json:json:20240303")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
}

tasks.register<Jar>("fatJar") {
    group = "build"
    description = "Builds the single-file JAR that Morphe Desktop runs as an APK download helper."
    archiveBaseName.set("apk-download-helper-desktop")
    archiveClassifier.set("")
    archiveVersion.set(helperVersionName)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes["Main-Class"] = "dev.rushi.apkdownloadhelper.desktop.DesktopHelperMainKt"
        attributes["Implementation-Version"] = helperVersionName
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get()
            .filter { it.name.endsWith(".jar") }
            .map { zipTree(it) }
    }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/MANIFEST.MF")
        exclude("module-info.class", "META-INF/versions/**/module-info.class")
    }
}
