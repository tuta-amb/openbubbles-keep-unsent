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
    classpath = pinCompile
    options.release.set(8)
    destinationDirectory.set(layout.buildDirectory.dir("injection/stubs"))
}
// The patched app shows this in Settings, so an installed build can be identified.
val patchVersionSource = layout.buildDirectory.dir("generated/patchVersion")
val generatePatchVersion by tasks.registering {
    val value = project.version.toString()
    inputs.property("version", value)
    outputs.dir(patchVersionSource)
    doLast {
        patchVersionSource.get().file("lol/stag/ob/runtime/PatchVersion.java").asFile.apply {
            parentFile.mkdirs()
            writeText("package lol.stag.ob.runtime;\n\nfinal class PatchVersion {\n    static final String VALUE = \"$value\";\n}\n")
        }
    }
}

fun injectionBundle(name: String, vararg sources: String) {
    val helper = tasks.register<JavaCompile>("compile${name}Helper") {
        source(injection.dir("src"))
        include(*sources)
        if (name == "Settings") source(files(patchVersionSource).builtBy(generatePatchVersion))
        classpath = pinCompile + files(compileHostStubs)
        if (name == "Receipt" || name == "AutoDownload") classpath += files(tasks.named("compileSettingsHelper"))
        options.release.set(8)
        destinationDirectory.set(layout.buildDirectory.dir("injection/$name/classes"))
    }
    val jar = tasks.register<Jar>("jar${name}Helper") {
        from(helper)
        archiveFileName.set("helper.jar")
        destinationDirectory.set(layout.buildDirectory.dir("injection/$name"))
    }
    val dexDir = layout.buildDirectory.dir("injection/$name/dex")
    val dex = tasks.register<JavaExec>("dex${name}Helper") {
        dependsOn(jar)
        classpath = dexCompiler
        mainClass.set("com.android.tools.r8.D8")
        inputs.file(jar.flatMap { it.archiveFile })
        inputs.files(pinCompile, compileHostStubs)
        outputs.dir(dexDir)
        doFirst {
            dexDir.get().asFile.mkdirs()
            args("--min-api", "28", "--output", dexDir.get().asFile.absolutePath)
            pinCompile.forEach { args("--classpath", it.absolutePath) }
            args(jar.get().archiveFile.get().asFile.absolutePath)
        }
    }
    tasks.processResources {
        dependsOn(dex)
        from(dexDir.map { it.file("classes.dex") }) { rename { "manual-${name.lowercase()}.mpe" } }
    }
}

injectionBundle("Pin", "**/Coordinates.java", "**/ManualPin.java")

injectionBundle("Dates", "**/MessageDates.java")
injectionBundle("Settings", "**/DisplaySettings.java", "**/PatchVersion.java")
injectionBundle("Receipt", "**/ManualReceipt.java", "**/ReceiptModes.java")
injectionBundle("EmojiSearch", "**/EmojiSearch.java", "**/EmojiNames.java")
injectionBundle("Unsent", "**/UnsentTint.java")

tasks.processResources { from(rootProject.file("third-party/UNICODE-LICENSE.txt")) }

injectionBundle("Inline", "**/InlineEffects.java")

injectionBundle("AutoDownload", "**/AutoDownload.java")
injectionBundle("SizeLabel", "**/SizeLabel.java")
