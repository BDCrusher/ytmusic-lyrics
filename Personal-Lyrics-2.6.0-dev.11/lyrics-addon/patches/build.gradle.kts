import org.jetbrains.kotlin.gradle.dsl.JvmTarget

group = "app.bdcrusher"

repositories {
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
    google()
}
patches {
    about {
        name = "BDCrusher Lyrics Add-on"
        description = "Precise lyric seeking for Morphe Third-party lyrics"
        author = "BDCrusher"
        contact = "na"
        source = "https://github.com/BDCrusher/ytmusic-lyrics"
        website = "https://github.com/BDCrusher/ytmusic-lyrics"
        license = "GPL-3.0"
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    compileOnly("io.github.morpheapp:morphe-patcher:2.9.0")
    testImplementation("io.github.morpheapp:morphe-patcher:2.9.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
}

val originalApk = providers.gradleProperty("originalApk")
val officialBundle = providers.gradleProperty("officialBundle")
tasks.test {
    useJUnitPlatform()
    maxHeapSize = "6g"
    dependsOn("buildAndroid")
    val addonBundle = project.tasks.named<Jar>("jar").flatMap { it.archiveFile }
    systemProperty("addonBundle", addonBundle.get().asFile.absolutePath)
    inputs.file(addonBundle)
    originalApk.orNull?.let { systemProperty("originalApk", it); inputs.file(it) }
    officialBundle.orNull?.let {
        systemProperty("officialBundle", it)
        // Patcher 2.9's extension resource helper resolves resources on its own loader.
        // The release MPP supplies those resources; remove test project's own patch classes.
        classpath = classpath.minus(sourceSets["main"].output) + files(it)
        inputs.file(it)
    }
}
