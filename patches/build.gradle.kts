group = "lol.stag.openbubbles"
patches {
    about {
        name = "OpenBubbles Patches"
        description = "Optional local controls for OpenBubbles"
        source = "https://github.com/tuta-amb/openbubbles-keep-unsent"
        author = "tuta-amb"
        contact = "https://github.com/tuta-amb/openbubbles-keep-unsent/issues"
        website = "https://github.com/tuta-amb/openbubbles-keep-unsent"
        license = "Unlicense"
    }
}

repositories {
    google()
    mavenCentral()
    maven("https://jitpack.io") { content { includeGroupByRegex("com[.]github[.]MorpheApp([.].*)?") } }
}
val pinCompile = configurations.create("pinCompile")
val dexCompiler = configurations.create("dexCompiler")

dependencies {
    pinCompile("com.google.android:android:4.1.1.4") { isTransitive = false }
    pinCompile("org.jetbrains.kotlin:kotlin-stdlib:1.9.25") { isTransitive = false }
    dexCompiler("com.android.tools:r8:8.13.6")
}

val injection = rootProject.layout.projectDirectory.dir("injection")
val compileHostStubs by tasks.registering(JavaCompile::class) {
    source(injection.dir("stubs"))
    classpath = files()
    options.release.set(8)
    destinationDirectory.set(layout.buildDirectory.dir("injection/stubs"))
}
val compilePinHelper by tasks.registering(JavaCompile::class) {
    source(injection.dir("src"))
    classpath = pinCompile + files(compileHostStubs)
    options.release.set(8)
    destinationDirectory.set(layout.buildDirectory.dir("injection/classes"))
}
val pinHelperJar by tasks.registering(Jar::class) {
    from(compilePinHelper)
    archiveFileName.set("pin-helper.jar")
    destinationDirectory.set(layout.buildDirectory.dir("injection"))
}
val pinDexDir = layout.buildDirectory.dir("injection/dex")
val dexPinHelper by tasks.registering(JavaExec::class) {
    dependsOn(pinHelperJar)
    classpath = dexCompiler
    mainClass.set("com.android.tools.r8.D8")
    inputs.file(pinHelperJar.flatMap { it.archiveFile })
    inputs.files(pinCompile, compileHostStubs)
    outputs.dir(pinDexDir)
    doFirst {
        pinDexDir.get().asFile.mkdirs()
        args("--min-api", "28", "--output", pinDexDir.get().asFile.absolutePath)
        pinCompile.forEach { args("--classpath", it.absolutePath) }
        args(pinHelperJar.get().archiveFile.get().asFile.absolutePath)
    }
}
tasks.processResources {
    dependsOn(dexPinHelper)
    from(pinDexDir.map { it.file("classes.dex") }) { rename { "manual-pin.mpe" } }
}
