/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.desktop.application.extended

import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.compose.desktop.application.dsl.AbstractDistributions
import org.jetbrains.compose.desktop.application.dsl.MacOSSigningSettings
import org.jetbrains.compose.desktop.application.internal.JvmApplicationContext
import org.jetbrains.compose.desktop.application.internal.composeDesktopTaskGroup
import org.jetbrains.compose.desktop.application.tasks.AbstractCreateDistributableTask
import org.jetbrains.compose.desktop.application.tasks.AbstractNativeMacApplicationPackageAppDirTask
import org.jetbrains.compose.desktop.tasks.AbstractComposeDesktopTask
import org.jetbrains.compose.desktop.tasks.AbstractUnpackDefaultComposeApplicationResourcesTask
import org.jetbrains.compose.internal.utils.OS
import org.jetbrains.compose.internal.utils.currentOS
import org.jetbrains.compose.internal.utils.ioFile
import org.jetbrains.compose.internal.utils.property
import org.jetbrains.compose.internal.utils.uppercaseFirstChar
import java.io.File

/**
 * `nativeDistributions { velopack { ... } }`: the packages for direct distribution, made by
 * Velopack's `vpk` on each OS, with the feed an installed application updates itself from:
 * `Setup.exe` and `.msi` on Windows, `.dmg` on macOS, a self-updating `.AppImage` on Linux.
 *
 * Writing the block, even an empty one, adds the `packageVelopack` task. Updating is the
 * application's part: it calls the Velopack SDK. `vpk` needs the .NET SDK on the build machine.
 */
open class VelopackSettings {
    internal var enabled = false

    /** The id of the application in the feed, which must not change between releases. Defaults to the package name. */
    var packId: String? = null

    /** The name users see. Defaults to the package name. */
    var title: String? = null

    /** The feed this release goes to. Without one `vpk` uses the name of the OS: `win`, `osx` or `linux`. */
    var channel: String? = null

    /** A Markdown file with what changed. */
    var releaseNotes: File? = null

    /**
     * Where the last release is served, for a build that starts empty, such as one in CI. It is
     * downloaded first, and `vpk` makes the delta package against it. The first release has
     * nothing there, and that is not an error.
     */
    var feedUrl: String? = null

    /**
     * The directory with the releases, kept between them, for a build that has them at hand
     * instead of at [feedUrl]. Without it the output directory starts empty at every run.
     */
    var directory: File? = null

    /** Whether Windows gets an `.msi` beside `Setup.exe`. */
    var msi: Boolean = true

    /** Options passed to `vpk pack` as they are, such as `--signTemplate` or `--notaryProfile`. */
    val args: MutableList<String> = mutableListOf()

    /** The `vpk` to use. Without it the one of [version] is installed for the build with `dotnet`. */
    var vpk: File? = null
    var version: String = DEFAULT_VERSION

    companion object {
        const val DEFAULT_VERSION = "1.2.161"
    }
}

/** What `vpk` is told, as a pure function of the application's metadata. */
internal object VelopackPack {
    /** Letters, digits, `.`, `_` and `-`: the id becomes file names, a directory and a URL. */
    private val packIdPattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")

    fun packId(configured: String?, packageName: String): String {
        if (configured != null) {
            check(packIdPattern.matches(configured)) {
                "`$configured` is not a Velopack id. Use letters, digits, `.`, `_` and `-` in velopack { packId }."
            }
            return configured
        }
        val derived = AppImageNames.fileSafe(packageName)
        check(packIdPattern.matches(derived)) { "No Velopack id can be made from the package name `$packageName`. Set velopack { packId }." }
        return derived
    }

    /** Velopack takes SemVer only: `1` and `1.2` are completed, and a fourth number is refused. */
    fun version(applicationVersion: String): String {
        val end = applicationVersion.indexOfFirst { it == '-' || it == '+' }.let { if (it < 0) applicationVersion.length else it }
        val numbers = applicationVersion.substring(0, end).split('.')
        check(numbers.size <= 3 && numbers.all { it.isNotEmpty() && it.all(Char::isDigit) }) {
            "Velopack needs a version of the form MAJOR.MINOR.PATCH with an optional suffix, and `$applicationVersion` is not one. Set nativeDistributions { packageVersion }."
        }
        val completed = (numbers + List(3 - numbers.size) { "0" }).joinToString(".") { it.trimStart('0').ifEmpty { "0" } }
        return completed + applicationVersion.substring(end)
    }

    fun runtime(os: OS, konanOrOsArch: String): String {
        val system = when (os) {
            OS.Windows -> "win"
            OS.MacOS -> "osx"
            OS.Linux -> "linux"
            else -> error("Velopack does not package for $os")
        }
        return "$system-" + if (AppImageNames.architecture(konanOrOsArch) == "aarch64") "arm64" else "x64"
    }

    fun download(url: String, channel: String?, output: File): List<String> =
        listOf("download", "http", "--url", url, "--outputDir", output.absolutePath, "--allowEmptyChannel") + channelArgs(channel)

    fun pack(
        os: OS, packId: String, version: String, packDir: File, mainExe: String?, title: String, authors: String?,
        runtime: String, channel: String?, icon: File?, releaseNotes: File?, msi: Boolean,
        signIdentity: String?, entitlements: File?, keychain: String?, extra: List<String>, output: File,
    ): List<String> = buildList {
        fun option(name: String, value: String?) {
            if (value != null) { add(name); add(value) }
        }
        add("pack")
        option("--packId", packId)
        option("--packVersion", version)
        option("--packDir", packDir.absolutePath)
        option("--outputDir", output.absolutePath)
        option("--packTitle", title)
        option("--packAuthors", authors)
        option("--runtime", runtime)
        // Without it vpk looks for an executable named like the package id, on macOS too.
        option("--mainExe", mainExe)
        option("--icon", icon?.absolutePath)
        option("--releaseNotes", releaseNotes?.absolutePath)
        addAll(channelArgs(channel))
        if (os == OS.Windows && msi) add("--msi")
        if (os == OS.MacOS) {
            option("--signAppIdentity", signIdentity)
            option("--signEntitlements", entitlements?.absolutePath)
            option("--keychain", keychain)
            // The .dmg is the package for macOS.
            add("--noInst")
        }
        addAll(extra)
    }

    /** `vpk` refuses an entitlements file with another extension, and the plugin's own default is a `.plist`. */
    fun entitlements(file: File, work: File): File =
        if (file.extension == "entitlements") file
        else file.copyTo(work.resolve("${file.nameWithoutExtension}.entitlements"), overwrite = true)

    private fun channelArgs(channel: String?) = if (channel == null) emptyList() else listOf("--channel", channel)

    /** The name of a macOS application's executable, from its `Info.plist` (XML, as jpackage and this plugin write it). */
    fun bundleExecutable(infoPlist: String): String =
        Regex("<key>\\s*CFBundleExecutable\\s*</key>\\s*<string>([^<]+)</string>").find(infoPlist)?.groupValues?.get(1)?.trim()
            ?: error("The application's Info.plist names no CFBundleExecutable")

    /** Starts the executable below the directory of the script, through any link to the script. */
    fun launcher(executablePath: String): String =
        "#!/bin/sh\nexec \"\$(dirname \"\$(readlink -f \"\$0\")\")/$executablePath\" \"\$@\"\n"
}

/** Packages the application directory (the `.app` on macOS) with `vpk`, for the OS the build runs on. */
@DisableCachingByDefault(because = "Runs vpk and adds to the releases that are there")
abstract class AbstractVelopackTask : AbstractComposeDesktopTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val payloadDir: DirectoryProperty = objects.directoryProperty()

    /** The executable's path inside [payloadDir], with forward slashes. Unset on macOS, where the bundle names it. */
    @get:Input
    @get:Optional
    val executablePath: Property<String> = objects.property()

    @get:Input
    val packId: Property<String> = objects.property()

    @get:Input
    val title: Property<String> = objects.property()

    @get:Input
    val appVersion: Property<String> = objects.property()

    @get:Input
    @get:Optional
    val vendor: Property<String> = objects.property()

    @get:Input
    val runtime: Property<String> = objects.property()

    @get:Input
    @get:Optional
    val channel: Property<String> = objects.property()

    @get:Input
    @get:Optional
    val feedUrl: Property<String> = objects.property()

    @get:Input
    val keepReleases: Property<Boolean> = objects.property()

    @get:Input
    val msi: Property<Boolean> = objects.property()

    @get:Input
    val extraArgs: ListProperty<String> = objects.listProperty(String::class.java)

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    val iconFile: RegularFileProperty = objects.fileProperty()

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    val releaseNotes: RegularFileProperty = objects.fileProperty()

    @get:Input
    @get:Optional
    val signIdentity: Property<String> = objects.property()

    @get:Input
    @get:Optional
    val signKeychain: Property<String> = objects.property()

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    val entitlements: RegularFileProperty = objects.fileProperty()

    @get:Input
    val vpkVersion: Property<String> = objects.property()

    @get:Internal
    val vpk: Property<File> = objects.property()

    @get:Internal
    val vpkInstallDir: DirectoryProperty = objects.directoryProperty()

    @get:OutputDirectory
    val destinationDir: DirectoryProperty = objects.directoryProperty()

    @TaskAction
    fun run() {
        val work = project.layout.buildDirectory.dir("compose/tmp/$name").get().asFile.apply { deleteRecursively(); mkdirs() }
        val out = destinationDir.ioFile
        if (!keepReleases.get()) out.deleteRecursively()
        out.mkdirs()
        val version = VelopackPack.version(appVersion.get())
        val tool = vpkTool()

        feedUrl.orNull?.let { url -> runExternalTool(tool, VelopackPack.download(url, channel.orNull, out)) }

        val payload = payloadDir.ioFile
        val executable = executablePath.orNull
        val bundleExecutable =
            if (currentOS == OS.MacOS) VelopackPack.bundleExecutable(payload.resolve("Contents/Info.plist").readText()) else null
        if (executable != null) {
            check(payload.resolve(executable).isFile) { "The payload has no executable at $executable (looked in ${payload.absolutePath})" }
        }
        // vpk takes the executable's name, so one in a subdirectory gets a script beside it.
        val nested = executable != null && '/' in executable
        val packDir = if (nested) {
            val staged = work.resolve("payload")
            payload.copyDirectory(staged)
            val script = staged.resolve(executable!!.substringAfterLast('/'))
            check(!script.exists()) { "The application directory already has a file named ${script.name}" }
            script.writeText(VelopackPack.launcher(executable))
            script.setExecutable(true, false)
            staged
        } else payload

        runExternalTool(
            tool,
            VelopackPack.pack(
                os = currentOS, packId = packId.get(), version = version, packDir = packDir,
                mainExe = bundleExecutable ?: executable?.substringAfterLast('/'), title = title.get(), authors = vendor.orNull,
                runtime = runtime.get(), channel = channel.orNull, icon = iconFile.orNull?.asFile,
                releaseNotes = releaseNotes.orNull?.asFile, msi = msi.get(), signIdentity = signIdentity.orNull,
                entitlements = entitlements.orNull?.asFile?.let { VelopackPack.entitlements(it, work) }, keychain = signKeychain.orNull,
                extra = extraArgs.get(), output = out,
            )
        )
        if (currentOS == OS.MacOS) makeDmg(work, out, version)
        logger.lifecycle("The Velopack packages and their feed are written to ${out.canonicalPath}")
    }

    /** Velopack makes no `.dmg`: its portable zip holds the application it prepared, updater included. */
    private fun makeDmg(work: File, out: File, version: String) {
        val portable = out.listFiles { f -> f.name.endsWith("-Portable.zip") }.orEmpty().maxByOrNull { it.lastModified() }
            ?: error("vpk wrote no portable zip to make the .dmg from")
        val image = work.resolve("dmg").apply { mkdirs() }
        runExternalTool(File("/usr/bin/ditto"), listOf("-x", "-k", portable.absolutePath, image.absolutePath))
        val app = image.listFiles { f -> f.name.endsWith(".app") }.orEmpty().singleOrNull()
            ?: error("${portable.name} does not hold one application")
        runExternalTool(File("/usr/bin/codesign"), listOf("--verify", "--deep", "--strict", app.absolutePath))
        java.nio.file.Files.createSymbolicLink(image.resolve("Applications").toPath(), File("/Applications").toPath())
        val dmg = out.resolve("${packId.get()}-$version.dmg").apply { delete() }
        runExternalTool(
            File("/usr/bin/hdiutil"),
            listOf("create", "-volname", title.get(), "-srcfolder", image.absolutePath, "-ov", "-format", "UDZO", dmg.absolutePath)
        )
        val sum = BundleChecksum.record(dmg)
        logger.lifecycle("The distribution is written to ${dmg.canonicalPath}")
        logger.lifecycle("Checksum: ${sum.readText().trim()}")
    }

    private fun vpkTool(): File {
        vpk.orNull?.let { return it }
        val dir = vpkInstallDir.ioFile
        val installed = dir.resolve(if (currentOS == OS.Windows) "vpk.exe" else "vpk")
        if (installed.isFile) return installed
        val dotnet = findTool("dotnet", ".exe")
            ?: error("Velopack's vpk needs the .NET SDK, and dotnet was not found on PATH. Install it from https://dotnet.microsoft.com, or set velopack { vpk }.")
        runExternalTool(dotnet, listOf("tool", "install", "vpk", "--version", vpkVersion.get(), "--tool-path", dir.absolutePath))
        check(installed.isFile) { "dotnet installed no ${installed.name} in ${dir.absolutePath}" }
        return installed
    }
}

/** What differs between the JVM and the Kotlin/Native path. */
internal class VelopackPayload(
    val taskName: String,
    val group: String,
    /** The task that makes the directory, signed when it signs. */
    val task: TaskProvider<*>,
    val dir: Provider<Directory>,
    val executable: Provider<String>?,
    val icon: Provider<RegularFile>?,
    val outputDir: Provider<Directory>,
    val architecture: String,
    val signing: MacOSSigningSettings? = null,
    val entitlements: Provider<RegularFile>? = null,
    val unpackDefaultResources: TaskProvider<*>,
)

@Suppress("UNCHECKED_CAST")
internal fun registerVelopack(
    project: Project, distributions: AbstractDistributions, version: String?, payload: VelopackPayload,
): TaskProvider<AbstractVelopackTask> {
    val settings = distributions.velopack
    fun <T : Any> nullable(fn: () -> T?): Provider<T> = project.provider(fn) as Provider<T>
    val name = project.provider { distributions.packageName ?: project.name }
    return project.tasks.register(payload.taskName, AbstractVelopackTask::class.java).also {
        it.configure { task ->
            task.group = payload.group
            task.description = "Makes the packages for direct distribution and their update feed with Velopack."
            task.dependsOn(payload.task, payload.unpackDefaultResources)
            task.payloadDir.set(payload.dir)
            payload.executable?.let { exe -> task.executablePath.set(exe) }
            task.packId.set(name.map { n -> VelopackPack.packId(settings.packId, n) })
            task.title.set(name.map { n -> settings.title ?: n })
            task.appVersion.set(project.provider {
                version ?: distributions.packageVersion ?: project.version.toString().takeIf { v -> v != "unspecified" } ?: "1.0.0"
            })
            task.vendor.set(nullable { distributions.vendor })
            task.runtime.set(VelopackPack.runtime(currentOS, payload.architecture))
            task.channel.set(nullable { settings.channel })
            task.feedUrl.set(nullable { settings.feedUrl })
            task.keepReleases.set(project.provider { settings.directory != null })
            task.msi.set(project.provider { settings.msi })
            task.extraArgs.set(project.provider { settings.args.toList() })
            payload.icon?.let { icon -> task.iconFile.set(icon) }
            task.releaseNotes.set(project.layout.file(nullable { settings.releaseNotes }))
            payload.signing?.let { signing ->
                // vpk adds its updater to the bundle, so the bundle is signed again: with the
                // application's certificate, or ad hoc ("-"), which Apple silicon asks for.
                task.signIdentity.set(project.provider {
                    if (signing.sign.get()) signing.identity.orNull ?: error("macOS { signing { sign } } is set without an identity") else "-"
                })
                task.signKeychain.set(signing.keychain)
            }
            payload.entitlements?.let { file -> task.entitlements.set(file) }
            task.vpkVersion.set(project.provider { settings.version })
            task.vpk.set(nullable { settings.vpk })
            task.vpkInstallDir.set(project.layout.dir(project.provider {
                project.gradle.gradleUserHomeDir.resolve("compose-velopack/${settings.version}")
            }))
            task.destinationDir.set(project.layout.dir(nullable { settings.directory }).orElse(payload.outputDir))
        }
    }
}

/** The JVM path: the directory `createDistributable` made, which on macOS is signed there. */
internal fun JvmApplicationContext.configureVelopack(
    createDistributable: TaskProvider<AbstractCreateDistributableTask>,
    unpackDefaultResources: TaskProvider<AbstractUnpackDefaultComposeApplicationResourcesTask>,
): TaskProvider<*>? {
    val distributions = app.nativeDistributions
    if (!distributions.velopack.enabled) return null
    val appDir = createDistributable.flatMap { it.destinationDir }
    val name = packageNameProvider
    val resources = unpackDefaultResources.map { it.resources }
    val macOS = distributions.macOS
    val payload = VelopackPayload(
        taskName = "package${buildType.classifier.uppercaseFirstChar()}Velopack",
        group = composeDesktopTaskGroup,
        task = createDistributable,
        dir = appDir.zip(name) { dir, n -> dir.dir(if (currentOS == OS.MacOS) "$n.app" else n) },
        executable = when (currentOS) {
            OS.Windows -> name.map { "$it.exe" }
            OS.Linux -> name.map { "bin/$it" }
            else -> null
        },
        icon = when (currentOS) {
            OS.Windows -> distributions.windows.iconFile.orElse(resources.flatMap { it.windowsIcon })
            OS.Linux -> distributions.linux.iconFile.orElse(resources.flatMap { it.linuxIcon })
            else -> null
        },
        outputDir = distributions.outputBaseDir.dir("$appDirName/velopack"),
        architecture = System.getProperty("os.arch"),
        signing = macOS.signing.takeIf { currentOS == OS.MacOS },
        entitlements = macOS.entitlementsFile.orElse(resources.flatMap { it.defaultEntitlements }).takeIf { currentOS == OS.MacOS },
        unpackDefaultResources = unpackDefaultResources,
    )
    val version = when (currentOS) {
        OS.Windows -> distributions.windows.packageVersion
        OS.Linux -> distributions.linux.packageVersion
        else -> macOS.packageVersion
    }
    return registerVelopack(project, distributions, version, payload)
}

/** The Kotlin/Native path. [dir] is the `.app`, the AppDir's `usr/bin` or the Windows folder. */
internal fun NativePackagingContext.configureVelopack(
    layoutTask: TaskProvider<*>, dir: Provider<Directory>, executable: Provider<String>?, icon: Provider<RegularFile>?,
    version: String?,
): TaskProvider<*>? {
    if (!distributions.velopack.enabled) return null
    val macOS = distributions.macOS
    return registerVelopack(
        project, distributions, version,
        VelopackPayload(
            taskName = taskName("packageVelopackNative"),
            group = "compose desktop (native)",
            task = layoutTask,
            dir = dir,
            executable = executable,
            icon = icon,
            outputDir = outputDir("velopack"),
            architecture = binary.target.name,
            signing = macOS.signing.takeIf { currentOS == OS.MacOS },
            entitlements = macOS.entitlementsFile.takeIf { currentOS == OS.MacOS && it.isPresent },
            unpackDefaultResources = unpackDefaultResources,
        )
    )
}
