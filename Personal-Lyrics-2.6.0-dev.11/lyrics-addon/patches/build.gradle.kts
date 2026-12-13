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
        description = "Better Lyrics renderer and precise seeking for Morphe"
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
    for (key in listOf("targetVersion", "targetVersionCode")) {
        providers.gradleProperty(key).orNull?.let { value ->
            systemProperty(key, value)
            inputs.property(key, value)
        }
    }
    originalApk.orNull?.let { systemProperty("originalApk", it); inputs.file(it) }
    officialBundle.orNull?.let {
        systemProperty("officialBundle", it)
        // Patcher 2.9's extension resource helper resolves resources on its own loader.
        // The release MPP supplies those resources; remove test project's own patch classes.
        classpath = classpath.minus(sourceSets["main"].output) + files(it)
        inputs.file(it)
    }
}

val androidSdk = providers.environmentVariable("ANDROID_HOME")
val rendererClasses = layout.buildDirectory.dir("renderer/classes")
val rendererDex = layout.buildDirectory.dir("renderer/dex")
val compileRenderer = tasks.register<JavaCompile>("compileRenderer") {
    source = fileTree("src/renderer/java") { include("**/*.java") }
    classpath = files(androidSdk.map { "$it/platforms/android-36/android.jar" })
    destinationDirectory = rendererClasses
    options.release = 8
}
val dexRenderer = tasks.register<Exec>("dexRenderer") {
    dependsOn(compileRenderer)
    inputs.dir(rendererClasses)
    outputs.dir(rendererDex)
    doFirst {
        val sdk = file(androidSdk.get())
        val tool = sdk.resolve("build-tools/36.0.0")
        val d8 = tool.resolve(if (System.getProperty("os.name").startsWith("Windows")) "d8.bat" else "d8")
        val output = rendererDex.get().asFile
        output.mkdirs()
        commandLine(listOf(d8.absolutePath, "--min-api", "28", "--lib",
            sdk.resolve("platforms/android-36/android.jar").absolutePath, "--output", output.absolutePath) +
            rendererClasses.get().asFile.walkTopDown().filter { it.extension == "class" }.map { it.absolutePath }.toList())
    }
}
tasks.processResources {
    dependsOn(dexRenderer)
    from(rendererDex.map { it.file("classes.dex") }) {
        into("bdcrusher-lyrics")
        rename { "renderer.mpe" }
    }
}
