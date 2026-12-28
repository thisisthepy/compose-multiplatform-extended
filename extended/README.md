# compose-multiplatform-extended

The Compose Gradle plugin, extended to ship a desktop application as a JVM app, one GraalVM native-image executable, or one Kotlin/Native executable, all from the same `compose.desktop` settings.

Korean: [README_ko.md](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/extended/README_ko.md)

This is thisisthepy's fork of
[JetBrains/compose-multiplatform](https://github.com/JetBrains/compose-multiplatform), the
repository of the Compose Gradle plugin. Its work lives on the `extended` branch. The
repository root stays as upstream has it. What the fork adds is either in the plugin under
`gradle-plugins/` or under `extended/`. It pairs with
[compose-multiplatform-core-extended](https://github.com/thisisthepy/compose-multiplatform-core-extended/blob/extended/extended/README.md),
the fork of the Compose libraries.

## Features

- One application, three outputs: `output = ApplicationOutput.Jvm`, `NativeImage` or
  `KotlinNative`. Name, version, vendor, icons and resources are written once in
  `nativeDistributions`.
- `packageNativeImage`: the application as one GraalVM native-image executable, with no Java
  runtime beside it (macOS arm64, Linux x64, Windows x64).
- `runNativeImageAgent`: records the reachability metadata the image is built from.
- AWT-free windows: with `windowing = ApplicationWindowing.AwtFree` the window comes from the
  extended window modules, not from the JDK's AWT. The window, input, IME, menu and chrome code
  lives in those modules, in core-extended's
  [`extended/window`](https://github.com/thisisthepy/compose-multiplatform-core-extended/blob/extended/extended/README.md#window-modules), not in this plugin. The window C layers (`appkit_window.m` on
  macOS, `x11_window.c` on Linux) are compiled and linked into the image, and CI builds and starts
  that image in the "Package (macos-arm64)" and "Package (linux-x64)" jobs of the "Extended native
  image" workflow. Windows is not implemented yet: its shared Win32 window layer is open in
  core-extended [#32](https://github.com/thisisthepy/compose-multiplatform-core-extended/pull/32)
  and compose-rust [#174](https://github.com/DarkPyonix/compose-rust/pull/174).
- Kotlin/Native desktop packaging tasks for macOS, Linux and Windows, with upstream's own
  `TargetFormat` names. They are merged and unit tested. CI links a real app into one executable
  on macOS and Linux (the Kotlin/Native cells of `extended-native-image.yml`); the packaging
  tasks themselves are not run on CI yet.
  See "What each kind of Kotlin/Native app produces" below for the status of each format.
- A command line program is a `.kexe` (signed on macOS) or an `.exe`, with no packaging.
- Run tasks for every output, and a Windows application that is DPI aware on a scaled display.
- Upstream's `compose` DSL and public API are unchanged, so an existing Compose project keeps
  working. New settings are additive.
- Design systems and the Liquid Glass material come from core-extended's
  [`extended/design-systems`](https://github.com/thisisthepy/compose-multiplatform-core-extended/blob/extended/extended/design-systems/README.md), which
  depends on published Compose only and never on a renderer.

## Why use it

Upstream's `compose.desktop` ships an application with a Java runtime packed beside it. That is
a larger download and a runtime to keep up to date. With this fork the same
project can also produce a single native executable, and it does so without AWT, so there is
nothing in the executable that the application does not use.

## Install

The plugin and the Compose libraries are on Maven Central, not on the Gradle Plugin Portal (the
Portal does not accept a fork of an active plugin). The newest plugin on Central is
`1.11.1-ext.3`. The `1.13.0-rc01-ext.2` libraries are on Central too, but the plugin of that
version is not released yet: build it locally as shown below. Add `mavenCentral()` to the
plugin repositories:

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories { mavenCentral(); gradlePluginPortal(); google() }
}
dependencyResolutionManagement {
    repositories { mavenCentral(); google() }
}
```

To use an unreleased build instead (today that includes `1.13.0-rc01-ext.3`), publish the core
fork's Compose and then the plugin to your local Maven repository, put `mavenLocal()` first in
both lists, and name the version you published (`1.13.0-rc01-ext.2-dev` here):

```sh
# in a checkout of compose-multiplatform-core-extended, branch extended
extended/compose/publish-local.sh desktop      # or macosArm64, linuxX64, linuxArm64

# in this repository
cd gradle-plugins
./gradlew --no-daemon :compose:publishToMavenLocal \
    -Pdeploy.version=1.13.0-rc01-ext.2-dev -Pcompose.version=1.13.0-rc01-ext.2
```

```kotlin
// build.gradle.kts
plugins {
    kotlin("jvm") version "2.2.20"
    kotlin("plugin.compose") version "2.2.20"
    id("org.thisisthepy.compose") version "1.11.1-ext.3"   // or the version you published locally
}
```

The plugin has this fork's own ID, so it sits beside JetBrains' `org.jetbrains.compose` without
either replacing the other. See [The Gradle plugin](#the-gradle-plugin).

### Gradle and the Android Gradle plugin

The plugin runs on Gradle 8.13 and later, and stops a build on an older Gradle with a message that says
so. Its integration tests run on Gradle 8.13 with AGP 8.13.2 and
on Gradle 9.5.0 with AGP 9.2.0.

An Android target needs AGP 9.1.0 or later, which needs Gradle 9.3.1 or later: Compose 1.13's Android
artifacts say so in their AAR metadata. A build that runs an Android task of a project on an older AGP
stops with a message from the plugin that names this range. On Gradle 8.13 the desktop, iOS and web
targets build, also in a project that has an Android target; Android does not.

## The three ways to ship

| Output | What you get | Task | Details |
|---|---|---|---|
| JVM | an application with a Java runtime beside it (dmg, deb, msi, ...) | `packageDistributionForCurrentOS` | upstream's, unchanged |
| GraalVM native image | one executable, no runtime | `packageNativeImage` | [One executable](#one-executable-packagenativeimage) below |
| Kotlin/Native | one executable per target, packaged with the same `TargetFormat`s (table below), or the bare `.kexe`/`.exe` for a command line program | `packageKotlinNative` |

The two native outputs, GraalVM native-image and Kotlin/Native, each produce one executable per
application, with no Java runtime beside it. `packageApplication` runs the one the `output`
setting names:

```kotlin
compose.desktop.application {
    mainClass = "hello.MainKt"
    output = ApplicationOutput.NativeImage      // Jvm (default), NativeImage or KotlinNative
    windowing = ApplicationWindowing.AwtFree    // Awt (default for Jvm) or AwtFree
    nativeDistributions {
        packageName = "Hello"
        packageVersion = "1.0.0"
    }
}
```

### Plugin IDs

This fork has two plugin IDs of its own. Owner, 2026-10-05: one for Compose applications and one
for command line programs.

- **Compose desktop**, `org.thisisthepy.compose` (`gradle-plugins/compose/build.gradle.kts`):
  applications with a Compose window, in all three outputs above. A Kotlin/Native window app is
  packaged. It handles the command line outputs too. See [The Gradle plugin](#the-gradle-plugin).
- **Kotlin/Native desktop for command line programs**, `org.thisisthepy.kotlin.native.desktop`:
  no Compose and no window. **Status: done**, from
  [#31](https://github.com/thisisthepy/compose-multiplatform-extended/pull/31)
  (`extended/kotlin-native-desktop`). The id follows the Kotlin build tooling's naming
  (`org.jetbrains.kotlin.native.cocoapods` maps to `org.thisisthepy.kotlin.native.<feature>`).
  Owner, 2026-10-05: [user] "두번째 플러그인은 패키지명 kotlin 빌드도구쪽이랑 맞춰".

What each kind of Kotlin/Native app produces. Owner, 2026-10-05:

> [user] "업스트림이 지원하는게 저렇게 다양하면 업스트림쪽에서 확장하는게 맞긴 하지. Mac: 앱은 .app 패키지는 .dmg 스토어 패키지는 .pkg / 리눅스: 앱 .appimage 패키지는 .deb/.rpm 스토어 패키지는 .flatpack / 윈도우: 앱 .exe 패키지는 .msi/.exe(설치) 스토어 패키지는 .msix / 이렇게 가자. 그럼 업스트림 기능 확장 정도이겠네."

| OS | App | Package | Store package |
|---|---|---|---|
| macOS | `.app` | `.dmg` | `.pkg` |
| Linux | `.AppImage` | `.deb`, `.rpm` | Flatpak |
| Windows | `.exe` | `.msi`, `.exe` (installer) | `.msix` |

The Compose plugin extends upstream's `nativeDistributions`: the same `TargetFormat`s that
already work on the JVM output work for a Kotlin/Native window app, and the formats upstream
lacks are added in the same style. Status of each, as of 2026-10-05:

| Format | Status |
|---|---|
| `.app`, `.dmg` | merged (upstream's tasks, plus signing and notarization); not yet built on CI |
| `.pkg` (App Store form) | merged; not yet built on CI |
| `.deb`, `.rpm` | merged; not yet built on CI |
| `.AppImage` | `packageVelopack` makes the self-updating one; the first task (`packageAppImageNative...`) is still there |
| `.exe` folder, `.msi` | `packageVelopack` makes the `.msi`; the first versions (`packageExeNative...`, `packageMsiNative...`) are still there |
| Windows installer `.exe` (Velopack `Setup.exe`) | `packageVelopack` |
| `.dmg` made from Velopack's portable zip | `packageVelopack` |
| Flatpak, `.msix` | `TargetFormat.Flatpak` and `TargetFormat.Msix`, on the JVM and the Kotlin/Native path; built on request by `extended-bundles.yml` (Flatpak on Ubuntu, unsigned MSIX on Windows). `packageFlatpakRepository` also adds the application to a Flatpak repository (`flatpak { repository { url; gpgKey } }`): a directory for any static web server, with the `.flatpakref` users install from and `flatpak update` follows |
| a real `.AppImage` file | not a format of its own: it comes from the Velopack packager, see below |
| Kotlin/Native link cells on CI | run in `extended-native-image.yml` (macOS arm64, Linux x64 and arm64); the packaging tasks are not run on CI yet |

Velopack builds the direct distribution formats on every OS, from one block and one task,
`packageVelopack` (`packageVelopackNative...` for a Kotlin/Native application):

```kotlin
nativeDistributions {
    velopack {
        packId = "org.example.hello"          // must not change between releases
        feedUrl = "https://example.org/feed"  // where the last release is, for the delta package
    }
}
```

| OS | Packages | Feed |
|---|---|---|
| Windows | `Setup.exe`, `.msi`, a portable zip | `releases.win.json`, full and delta packages |
| macOS | `.dmg` (from the `.app` in the portable zip, because Velopack makes no dmg), the portable zip | `releases.osx.json`, full and delta packages |
| Linux | a self-updating `.AppImage` | `releases.linux.json`, full and delta packages |

Upload the whole output directory to one address. The build machine needs the .NET SDK, with
which the plugin installs Velopack's `vpk` at a fixed version. On macOS the application is signed
again after Velopack adds its updater, with the certificate of `macOS { signing }` or ad hoc.
The application has to start the Velopack SDK first thing in `main`: `Setup.exe` starts the
application with `--veloapp-...` arguments and waits for it to exit. Owner, 2026-10-05:

> [user] "윈도우는 Velopack으로 하자. NSIS랑 wix는 너무 별로야."

The plugin produces the packages and the update feed artifacts (full and delta packages and
`releases.<channel>.json`). Updating an installed application is not the plugin's job:
application developers use the Velopack SDK directly. Owner, 2026-10-05:

> [user] "업데이트 sdk 때문에 그런거면 그건 우리가 커버쳐줄 부분은 아닌거같아."

Signing. `.dmg`, `.msi` and the installer `.exe` install unsigned and are the default way to
distribute. `.pkg` and `.msix` are store formats: they are for store submission (the store
re-signs) or for when a certificate exists.

For command line programs:

> [user] "Cli 플러그인에는 확장자 .kexe랑 .exe가 맞지. .kexe에 서명하면 되고. .app이랑 .appimage는 gui 앱일때 하는게 맞는거같고 .msi 패키지는 너무 갔어"

A command line program is not packaged: the executable is the output. On macOS the `.kexe` is
signed, ad hoc by default (the linker's signature is kept, and made again after any edit
after the link) or with a Developer ID when a certificate is configured. Notarization cannot
be stapled to a bare file, so it is an optional task that submits a zip. The JVM output keeps
upstream's `nativeDistributions` formats.

### Windows needs the MSVC Build Tools

The final link of a Windows executable is MSVC's, on both native paths. A GraalVM native image
on Windows is linked by MSVC today. Every `mingwX64` target ships as a final MSVC executable too:
Kotlin/Native compiles MinGW objects, which are rewritten so the MSVC linker accepts them, and the
MSVC linker links them with Skia and the window C layer, which are MSVC builds. There is no
MinGW-only path. The owner decided this on 2026-10-05:

> [user] "Msvc 있어야 하는게 뭐 어때서? 나는 물어보는거잖아. Mingw 우회 구현을 넣지 마. Extended는 Mingw 타겟도 전부 최종 msvc 앱으로 나가도록 하면 되는거지 그냥."

Install Visual Studio Build Tools with the MSVC toolset v14.51 or later, `clang-cl` and the
Windows SDK. The GraalVM native image on Windows has the same toolset requirement (below).

**Status: done** for Kotlin/Native, from
[#31](https://github.com/thisisthepy/compose-multiplatform-extended/pull/31):
`org.thisisthepy.kotlin.native.desktop` links every `mingwX64` executable with MSVC, finds the
tools at the start of the build and stops with an install message when one is missing, and
links the MSVC half a library publishes beside its klib (skiko for mingwX64, with Skia and
its ICU data compiled in), so the program is one file. The `extended-kotlin-msvc` workflow
links and runs a program with it on Windows, and the core fork's `extended-publish-local`
workflow links and runs a Compose program from the published repository alone.

### macOS signing and notarization

The Kotlin/Native `.app` is signed by `signDistributableNative...` (a `.kexe` by `signExecutableNative...`): with a Developer ID
identity when `nativeDistributions.macOS.signing { identity = "..." }` is set, ad hoc
otherwise (enough to run on the machine that built it). `notarizeDmgNative...` submits the
dmg with `macOS.notarization { appleID, password, teamID }` and staples the ticket. Without
credentials it prints "Skipping notarization" and succeeds, so CI without Apple credentials
still passes. See
[`gradle-plugin-kn`](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/extended/gradle-plugin-kn/README.md)
for every task and the Linux and Windows prerequisites.

## What it adds, in detail

| Addition | Status | Where |
|---|---|---|
| `packageNativeImage`: a Compose desktop application as one GraalVM native-image executable on macOS arm64, Linux x64 and Windows x64 | implemented | [`extended/native-image`](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/extended/native-image/README.md) |
| `runNativeImageAgent`: the reachability metadata the image is built from | implemented | same |
| Kotlin/Native packaging and run tasks (macOS, Linux, Windows) | implemented | [`extended/gradle-plugin-kn`](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/extended/gradle-plugin-kn/README.md) |
| Windows: a DPI-aware executable, and a check for an old MSVC toolset before the link | implemented | [#8](https://github.com/thisisthepy/compose-multiplatform-extended/pull/8) |
| Windows on a real display (the probe renders off screen) | planned | [`extended/native-image`](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/extended/native-image/README.md#not-yet) |
| Plugin ID `org.thisisthepy.compose`, aliases resolving to the core fork's `org.thisisthepy.compose.*` libraries | implemented | [The Gradle plugin](#the-gradle-plugin) |

The Compose libraries this pairs with, and the static skiko archive the image links, come from
[thisisthepy/compose-multiplatform-core-extended](https://github.com/thisisthepy/compose-multiplatform-core-extended/blob/extended/extended/README.md).

## One executable: packageNativeImage

What `compose.desktop` makes today is an application with a Java runtime packed beside it.
`packageNativeImage` makes a GraalVM native image instead: one file, no runtime, nothing
unpacked at start. AWT, JAWT and Skia are linked in from static archives, because a single
executable cannot open them as separate files. The per-directory README explains each piece,
per platform, with what was measured:
[extended/native-image/README.md](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/extended/native-image/README.md).

### Requirements

- **GraalVM, by windowing.** With `windowing = Awt`, Liberica NIK 25 Full: the image links the
  JDK's AWT statically, and only a distribution that ships the JDK's static archives can do
  that. The task stops with that reason when they are missing. Measured with NIK 25.0.4.1.
  With `windowing = AwtFree` on macOS, upstream GraalVM 25 (`graalvm-community-jdk-25`): the
  AppKit window takes its calls on the process's first thread, so `main` has to run there,
  and Liberica NIK runs `main` on a new thread on macOS whatever `-H:-RunMainInNewThread` says.
  The image it builds would hang at its first window call, so the task refuses NIK there
  before building, and says which GraalVM to use. On Linux either one works.
- **The static skiko archive**, from `extended/skiko/build-skiko-static-jvm.sh` in
  compose-multiplatform-core-extended, built on the same system. A single executable cannot
  load Skia from a file.
- **The host is the target.** native-image builds for the system it runs on, so Linux is
  built on Linux and Windows on Windows.
- **Linux x64:** the X11, GL, fontconfig, freetype and dbus development packages that the
  [Linux probe workflow](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/.github/workflows/native-image-linux-probe.yml)
  installs.
- **Windows x64:**
  - Run from an x64 Native Tools Command Prompt (or after `vcvars64.bat`), because the task
    finds the MSVC libraries on `LIB` and calls `cl` and `dumpbin`.
  - MSVC toolset 14.51 or later. Skia's archives call runtime helpers that 14.43 lacks
    (`__std_find_first_of_trivial_pos_1`), so an older toolset fails at the link. Today that
    failure names only the missing symbol; #8 makes the task say so before the link.
  - `clang-cl` on PATH for the skiko archive, because skiko compiles its Windows bindings with
    it: `winget install LLVM.LLVM`, or Visual Studio's "C++ Clang Compiler for Windows".

### Configure

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        mavenLocal()
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}
dependencyResolutionManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        google()
    }
}
```

```kotlin
// build.gradle.kts
plugins {
    kotlin("jvm") version "2.2.20"
    kotlin("plugin.compose") version "2.2.20"
    id("org.thisisthepy.compose") version "1.13.0-rc01-ext.2-dev"
}

dependencies {
    implementation(compose.desktop.currentOs)
}

compose.desktop.application {
    mainClass = "hello.MainKt"
    nativeImage {
        graalvmHome = "/path/to/liberica-nik-25-full"      // or GRAALVM_HOME
        skikoStaticDirectory = file("/path/to/work/out/macos-arm64")
    }
}
```

The `nativeImage { }` block takes:

| Property | Meaning | Default |
|---|---|---|
| `graalvmHome` | The GraalVM that builds the image | `GRAALVM_HOME` |
| `skikoStaticDirectory` | `build-skiko-static-jvm.sh` output: `libskiko-static.a` (`skiko-static.lib` on Windows) and `skia/` | required |
| `imageName` | The executable's name | the application's package name |
| `metadataDirectory` | Where `runNativeImageAgent` writes and `packageNativeImage` reads the metadata | `src/main/native-image` |
| `buildArgs` | Extra arguments for native-image, passed unchanged after the plugin's own (for FFM, `--enable-native-access=ALL-UNNAMED`) | none |
| `besideExecutable { }` | A copy spec of files the application needs beside its executable; `stageNativeImage` lays them out with it in `build/compose/native-image-staged/<app>` | nothing staged |

[`extended/native-image/hello`](https://github.com/thisisthepy/compose-multiplatform-extended/tree/extended/extended/native-image/hello)
is a complete project set up this way.

### Run

```sh
./gradlew runNativeImageAgent    # the application on GraalVM's JVM, writing src/main/native-image
./gradlew packageNativeImage     # build/compose/native-image/main/<name>
```

`runNativeImageAgent` runs the application on GraalVM's own `java` with the tracing agent,
merging what it sees into `metadataDirectory`. The agent writes on a clean exit, so close the
application rather than kill it. Run it again after a change that reaches new classes or
resources. Keep the directory with the sources, because `packageNativeImage` builds from it.

A library's `META-INF/native-image` metadata, `foreign` registrations for FFM included, is read
by native-image from the library's jar and needs nothing in this block.

`packageNativeImage` writes one executable and nothing beside it, even when `besideExecutable`
names files: those go to the staged directory, which `packageApplication` then makes.

It is registered once per application rather than once per build type: GraalVM optimises the image whatever the build
type, and ProGuard's output is not what an image should be analysed from.

## The Gradle plugin

The plugin is published under this fork's own name, so that it can sit beside JetBrains'
`org.jetbrains.compose` without either replacing the other. The implementation class and the
`compose { }` DSL stay JetBrains', so an existing build only changes its `plugins { }` line.

- plugin ID: `org.thisisthepy.compose` (marker
  `org.thisisthepy.compose:org.thisisthepy.compose.gradle.plugin`)
- artifact: `org.thisisthepy.compose:compose-gradle-plugin`
- version: `<upstream version>-ext.<N>`, `1.13.0-rc01-ext.3` by default (`gradle-plugins/gradle.properties`);
  `-ext.<N>-dev` for a local build. The probes and samples use `1.13.0-rc01-ext.2-dev`.
- do not use Compose `1.11.1-ext.1` or `1.11.1-ext.2` from Maven Central: their POMs lack the
  marker that makes Gradle read the module metadata, so the libraries resolve to nothing and the
  code compiles without Compose (`Unresolved reference 'androidx'`). `1.11.1-ext.3` and later,
  and `1.13.0-rc01-ext.2`, are fine ([#94](https://github.com/thisisthepy/compose-multiplatform-extended/issues/94)).
  The samples here and their workflows use `1.13.0-rc01-ext.2` from Maven Central.
- the aliases (`compose.desktop.currentOs`, `compose.foundation`, `compose.material3` and the rest)
  resolve to compose-multiplatform-core-extended's `org.thisisthepy.compose.*` libraries at
  `-Pcompose.version` and `-Pcompose.material3.version` (`1.13.0-rc01-ext.3`, which is in local Maven repositories only).
  `compose("org.jetbrains.compose.ui:ui")` is turned into the fork's
  coordinate too.
- a library built against JetBrains' Compose (JetBrains' lifecycle and navigation, and most
  third-party Compose libraries) runs on the fork's: every `org.jetbrains.compose.<x>:<y>` it
  names, in the groups the fork publishes (`runtime`, `ui`, `foundation`, `animation`,
  `material`, `material3`, `desktop`, and on the 1.11 line `annotation-internal` and
  `collection-internal`, which the fork stopped publishing with 1.13), is resolved
  as `org.thisisthepy.compose.<x>:<y>` at the version above. Otherwise the two are different
  modules to Gradle, and the classpath carries two Compose UIs. `material-icons-extended`,
  which only JetBrains publishes, stays JetBrains' (`material-icons-core` is the fork's from 1.13). `org.thisisthepy.compose.substituteJetBrainsCompose=false`
  in `gradle.properties` keeps every JetBrains module as it is asked for.
  This applies where the libraries are jars (the JVM and Android). Kotlin/Native, Wasm and JS
  keep the JetBrains modules a library asks for: a klib is linked against the modules it was
  compiled with by name, the fork's klibs are named `org.thisisthepy.compose.*`, and a library
  built against JetBrains' klibs fails on them at run time with an `IrLinkageError`
  (compose-multiplatform-core-extended [#431](https://github.com/thisisthepy/compose-multiplatform-core-extended/issues/431)).
- `components-resources` is the fork's from 1.13, on every platform:
  `org.thisisthepy.compose.components:components-resources` at the Compose version, which
  `compose.components.resources` names and which a request for JetBrains'
  `org.jetbrains.compose.components:components-resources` is resolved as. JetBrains' own depends
  on JetBrains' Compose klibs, and a JS or Wasm application that also has the fork's does not
  link (`IrPropertySymbolImpl is already bound`). [`extended/components`](components/README.md)
  builds it from upstream's sources.
- the other components (`components-ui-tooling-preview`, the SplitPane, the animated image) and
  Compose HTML stay JetBrains', at the upstream version (`1.13.0-rc01`): the first has no Compose
  dependency and the next two are jars. Compose HTML is built on JetBrains' runtime klib and is
  not for use beside the fork's Compose.
- a desktop classpath gets one skiko-awt, the fork's (`org.thisisthepy.compose.skiko:skiko-awt`):
  JetBrains' natives depend on `org.jetbrains.skiko:skiko-awt` again, and the plugin resolves the
  two to the fork's. The dependency compatibility check compares a request for
  `org.jetbrains.skiko` that the fork's skiko-awt answers with the skiko version that jar was
  built from.
- the hot reload dev tools, a window of their own, run JetBrains' Compose at the version hot
  reload was built with; the application keeps the fork's.

```sh
cd gradle-plugins
./gradlew --no-daemon :compose:publishToMavenLocal \
    -Pdeploy.version=1.13.0-rc01-ext.2-dev -Pcompose.version=1.13.0-rc01-ext.2
```

```kotlin
plugins {
    id("org.thisisthepy.compose") version "1.13.0-rc01-ext.2-dev"
}
```

The libraries the aliases name are on Maven Central. To use a build of them that is not
released, publish them from the core fork first (`extended/compose/publish-local.sh`, see the core fork's
[Maven coordinates](https://github.com/thisisthepy/compose-multiplatform-core-extended/blob/extended/extended/README.md#maven-coordinates)).

## Dev builds on GitHub Packages

A manual run of the publish workflow with mode `dev` on `extended` (no merge starts it: the
organization's workflows are started by hand) publishes the plugin, its marker and the libraries beside it to
GitHub Packages as `<deploy.version>-dev.<commit>.<core commit>`: the first ten characters of
this repository's merge commit, then of the core fork commit whose dev build the plugin's
aliases name (`1.13.0-rc01-ext.2-dev.0123456789.abcdef0123`, for example). That core build is the
one the run names in its `core_commit` input (a dev run without it fails), and each core dev publish
starts a plugin dev build against itself that way, so every plugin dev build names Compose
libraries that exist on GitHub Packages. `.github/workflows/extended-publish.yml` does it, and
checks the build before uploading: no fork version without the suffix, every plugin ID
applied from the build alone, and the versions the plugin carries inside. Not signed.

The repository is `https://maven.pkg.github.com/thisisthepy/compose-multiplatform-extended`, and
the libraries are in `https://maven.pkg.github.com/thisisthepy/compose-multiplatform-core-extended`.
GitHub Packages asks for credentials on every Maven download, public packages included: in a
workflow of the publishing repository `GITHUB_TOKEN` with `packages: read` works; anywhere else,
including another repository's workflow, use a personal access token (classic) with the
`read:packages` scope, since the Maven registry has no per-package access setting that would let
another repository's `GITHUB_TOKEN` in.

```kotlin
// settings.gradle.kts
// pluginManagement is evaluated before the rest of the script, so each block names its
// repository in full.
pluginManagement {
    repositories {
        maven("https://maven.pkg.github.com/thisisthepy/compose-multiplatform-extended") {
            credentials {
                username = providers.environmentVariable("GITHUB_ACTOR").orNull ?: "token"
                password = providers.environmentVariable("GITHUB_PACKAGES_TOKEN").get()
            }
            content { includeGroupByRegex("org\\.thisisthepy(\\..*)?") }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositories {
        maven("https://maven.pkg.github.com/thisisthepy/compose-multiplatform-core-extended") {
            credentials {
                username = providers.environmentVariable("GITHUB_ACTOR").orNull ?: "token"
                password = providers.environmentVariable("GITHUB_PACKAGES_TOKEN").get()
            }
            content { includeGroupByRegex("org\\.thisisthepy(\\..*)?") }
        }
        mavenCentral()
        google()
    }
}
```

```kotlin
// build.gradle.kts
plugins {
    id("org.thisisthepy.compose") version "1.13.0-rc01-ext.2-dev.<commit>.<core commit>"
}
```

Until a plugin dev build exists for the core build you want, name the libraries by their
explicit `-dev.<core commit>` coordinates
(`org.thisisthepy.compose.foundation:foundation:1.13.0-rc01-ext.2-dev.<core commit>`) instead of
the aliases, and keep every fork library at the same core commit.
