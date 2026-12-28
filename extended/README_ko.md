# compose-multiplatform-extended

Compose Gradle 플러그인을 확장해, 같은 `compose.desktop` 설정으로 데스크톱 애플리케이션을 JVM 앱, GraalVM native-image 실행 파일 하나, Kotlin/Native 실행 파일 하나 중 어느 쪽으로든 내보냅니다.

English: [README.md](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/extended/README.md)

Compose Gradle 플러그인의 저장소인
[JetBrains/compose-multiplatform](https://github.com/JetBrains/compose-multiplatform) 을 thisisthepy
가 포크한 저장소입니다. 작업은 `extended` 브랜치에 있습니다. 저장소 루트는 업스트림 그대로 둡니다.
포크가 더한 것은 `gradle-plugins/` 아래의 플러그인에 있거나 `extended/` 아래에 있습니다. Compose 라이브러리의 포크인
[compose-multiplatform-core-extended](https://github.com/thisisthepy/compose-multiplatform-core-extended/blob/extended/extended/README_ko.md)
와 짝을 이룹니다.

## 기능

- 애플리케이션 하나, 출력 셋: `output = ApplicationOutput.Jvm`, `NativeImage`, `KotlinNative`. 이름, 버전, 제작사, 아이콘, 리소스는 `nativeDistributions` 에 한 번만 적습니다.
- `packageNativeImage`: 애플리케이션을 GraalVM native-image 실행 파일 하나로 만듭니다. 옆에 Java 런타임이 없습니다 (macOS arm64, Linux x64, Windows x64).
- `runNativeImageAgent`: 이미지를 빌드할 때 쓰는 reachability 메타데이터를 기록합니다.
- AWT 없는 창: `windowing = ApplicationWindowing.AwtFree` 를 쓰면 창이 JDK 의 AWT 가 아니라 extended 창 모듈에서 옵니다. 창, 입력, IME, 메뉴, 크롬 코드는 이 플러그인이 아니라 core-extended 의 [`extended/window`](https://github.com/thisisthepy/compose-multiplatform-core-extended/blob/extended/extended/README_ko.md#창-모듈) 에 있는 그 모듈들에 있습니다. 창 C 계층(macOS 의 `appkit_window.m`, Linux 의 `x11_window.c`)은 이미지에 컴파일되어 링크되며, CI 의 "Extended native image" 워크플로 중 "Package (macos-arm64)" 와 "Package (linux-x64)" 잡이 그 이미지를 빌드하고 실행합니다. Windows 는 아직 구현되지 않았습니다. 공유 Win32 창 계층은 core-extended [#32](https://github.com/thisisthepy/compose-multiplatform-core-extended/pull/32) 와 compose-rust [#174](https://github.com/DarkPyonix/compose-rust/pull/174) 에서 열려 있습니다.
- macOS, Linux, Windows 용 Kotlin/Native 데스크톱 패키징 태스크. 업스트림의 `TargetFormat` 이름을 그대로 씁니다. 병합되어 단위 테스트를 거쳤습니다. CI 는 macOS 와 Linux 에서 실제 앱을 실행 파일 하나로 링크합니다(`extended-native-image.yml` 의 Kotlin/Native 셀). 패키징 태스크 자체는 아직 CI 에서 돌리지 않습니다. 형식별 상태는 아래 "Kotlin/Native 앱 종류별 출력" 을 보십시오.
- 명령줄 프로그램은 `.kexe`(macOS 에서는 서명) 또는 `.exe` 이고 패키징은 하지 않습니다.
- 모든 출력의 실행 태스크, 그리고 배율이 적용된 화면에서 DPI 를 인식하는 Windows 애플리케이션.
- 업스트림의 `compose` DSL 과 공개 API 는 그대로입니다. 기존 Compose 프로젝트가 그대로 동작하고, 새 설정은 추가만 합니다.
- 디자인 시스템과 Liquid Glass 재질은 core-extended 의 [`extended/design-systems`](https://github.com/thisisthepy/compose-multiplatform-core-extended/blob/extended/extended/design-systems/README.md) 에서 옵니다. 배포된 Compose 에만 의존하고 렌더러에는 절대 의존하지 않습니다.

## 왜 쓰는가

업스트림의 `compose.desktop` 은 Java 런타임을 옆에 담아 애플리케이션을 내보냅니다. 내려받는 크기가 더 크고,
런타임도 계속 갱신해야 합니다. 이 포크에서는 같은 프로젝트로 네이티브 실행 파일 하나도 만들 수 있고,
AWT 없이 만들기 때문에 애플리케이션이 쓰지 않는 것은 실행 파일에 들어가지 않습니다.

## 설치

플러그인과 Compose 라이브러리는 Maven Central 에 있습니다. Gradle Plugin Portal 에는 없습니다. 활성 플러그인의
포크는 Portal 이 받지 않습니다. Central 에 있는 가장 새 플러그인은 `1.11.1-ext.3` 입니다. `1.13.0-rc01-ext.2`
라이브러리도 Central 에 있지만 그 버전의 플러그인은 아직 나오지 않았으므로 아래처럼 로컬에서 빌드합니다.
플러그인 저장소에 `mavenCentral()` 을 넣습니다.

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories { mavenCentral(); gradlePluginPortal(); google() }
}
dependencyResolutionManagement {
    repositories { mavenCentral(); google() }
}
```

아직 나오지 않은 빌드(지금은 `1.13.0-rc01-ext.3` 포함)를 쓰려면 core 포크의 Compose 를, 그다음 플러그인을
로컬 Maven 저장소에 게시하고, 두 목록 맨 앞에 `mavenLocal()` 을 두고, 게시한 버전(여기서는
`1.13.0-rc01-ext.2-dev`)을 적습니다.

```sh
# compose-multiplatform-core-extended 의 extended 브랜치 체크아웃에서
extended/compose/publish-local.sh desktop      # 또는 macosArm64, linuxX64, linuxArm64

# 이 저장소에서
cd gradle-plugins
./gradlew --no-daemon :compose:publishToMavenLocal \
    -Pdeploy.version=1.13.0-rc01-ext.2-dev -Pcompose.version=1.13.0-rc01-ext.2
```

`build.gradle.kts` 는 영어 README 의 Install 절과 같습니다. 플러그인 ID 는
`org.thisisthepy.compose` 입니다. 이 포크 자신의 ID 라서 JetBrains 의 `org.jetbrains.compose` 옆에 두어도
어느 쪽도 다른 쪽을 대신하지 않습니다.

### Gradle 과 Android Gradle 플러그인

플러그인은 Gradle 8.13 이상에서 동작하고, 그보다 낮은 Gradle 에서는 그 범위를 알리는 메시지와 함께
빌드를 멈춘다. 통합 테스트는 Gradle 8.13 + AGP 8.13.2 와 Gradle 9.5.0 +
AGP 9.2.0 에서 돈다.

Android 타깃은 AGP 9.1.0 이상이 필요하고, AGP 9.1 은 Gradle 9.3.1 이상이 필요하다. Compose 1.13 의
Android 아티팩트가 AAR 메타데이터에 그렇게 적어 두었다. 그보다 낮은 AGP 로 프로젝트의 Android 태스크를
실행하는 빌드는 플러그인이 이 범위를 알리는 메시지와 함께 멈춘다. Gradle 8.13 에서는 데스크톱, iOS, 웹
타깃이 빌드되고(Android 타깃이 함께 있는 프로젝트에서도), Android 는 빌드되지 않는다.

## 출하하는 세 가지 방법

| 출력 | 결과 | 태스크 | 자세히 |
|---|---|---|---|
| JVM | Java 런타임을 옆에 둔 애플리케이션 (dmg, deb, msi 등) | `packageDistributionForCurrentOS` | 업스트림 그대로 |
| GraalVM native image | 런타임 없는 실행 파일 하나 | `packageNativeImage` | 아래 "실행 파일 하나" |
| Kotlin/Native | 타깃마다 실행 파일 하나를 같은 `TargetFormat` 으로 패키징(아래 표), 명령줄 프로그램은 패키징 없는 `.kexe`/`.exe` | `packageKotlinNative` |

두 네이티브 출력인 GraalVM native-image 와 Kotlin/Native 는 각각 애플리케이션마다 실행 파일 하나를
만들고, 옆에 Java 런타임을 두지 않습니다. `packageApplication` 은 `output` 설정이 가리키는 출력을 실행합니다.

### 플러그인 ID

이 포크는 자신의 플러그인 ID 를 둘 가집니다. 소유자, 2026-10-05: Compose 애플리케이션용 하나, 명령줄
프로그램용 하나.

- **Compose 데스크톱**, `org.thisisthepy.compose` (`gradle-plugins/compose/build.gradle.kts`): Compose 창이 있는 애플리케이션. 위 세 출력을 모두 냅니다. 창이 있는 Kotlin/Native 앱은 패키징합니다. 명령줄 출력도 맡습니다([Gradle 플러그인](#gradle-플러그인) 참고).
- **명령줄 프로그램용 Kotlin/Native 데스크톱**, `org.thisisthepy.kotlin.native.desktop`: Compose 도 창도 없습니다. **상태: 완료.** [#31](https://github.com/thisisthepy/compose-multiplatform-extended/pull/31) 부터 있습니다(`extended/kotlin-native-desktop`). ID 는 Kotlin 빌드 도구의 이름 규칙을 따릅니다
  (`org.jetbrains.kotlin.native.cocoapods` 는 `org.thisisthepy.kotlin.native.<feature>` 에 대응합니다). 소유자, 2026-10-05: [user] "두번째 플러그인은 패키지명 kotlin 빌드도구쪽이랑 맞춰".

Kotlin/Native 앱 종류별 출력입니다. 소유자, 2026-10-05:

> [user] "업스트림이 지원하는게 저렇게 다양하면 업스트림쪽에서 확장하는게 맞긴 하지. Mac: 앱은 .app 패키지는 .dmg 스토어 패키지는 .pkg / 리눅스: 앱 .appimage 패키지는 .deb/.rpm 스토어 패키지는 .flatpack / 윈도우: 앱 .exe 패키지는 .msi/.exe(설치) 스토어 패키지는 .msix / 이렇게 가자. 그럼 업스트림 기능 확장 정도이겠네."

| OS | 앱 | 패키지 | 스토어 패키지 |
|---|---|---|---|
| macOS | `.app` | `.dmg` | `.pkg` |
| Linux | `.AppImage` | `.deb`, `.rpm` | Flatpak |
| Windows | `.exe` | `.msi`, `.exe`(설치) | `.msix` |

Compose 플러그인은 업스트림의 `nativeDistributions` 를 확장합니다. JVM 출력에서 이미 동작하는 `TargetFormat` 이 Kotlin/Native 창 앱에서도 동작하고, 업스트림에 없는 형식은 같은 방식으로 더합니다. 형식별 상태는 2026-10-05 기준입니다.

| 형식 | 상태 |
|---|---|
| `.app`, `.dmg` | 병합됨(업스트림 태스크에 서명과 공증 추가). 아직 CI 에서 빌드하지 않음 |
| `.pkg`(App Store 형식) | 병합됨. 아직 CI 에서 빌드하지 않음 |
| `.deb`, `.rpm` | 병합됨. 아직 CI 에서 빌드하지 않음 |
| `.AppImage` | `packageVelopack` 이 자동 업데이트되는 AppImage 를 만듭니다. 첫 태스크(`packageAppImageNative...`)도 남아 있습니다 |
| `.exe` 폴더, `.msi` | `packageVelopack` 이 `.msi` 를 만듭니다. 첫 버전(`packageExeNative...`, `packageMsiNative...`)도 남아 있습니다 |
| Windows 설치용 `.exe`(Velopack `Setup.exe`) | `packageVelopack` |
| Velopack portable zip 으로 만드는 `.dmg` | `packageVelopack` |
| Flatpak, `.msix` | `TargetFormat.Flatpak` 과 `TargetFormat.Msix`. JVM 경로와 Kotlin/Native 경로 모두. `extended-bundles.yml` 이 요청 시 빌드합니다(Ubuntu 에서 Flatpak, Windows 에서 서명 없는 MSIX). `packageFlatpakRepository` 는 앱을 Flatpak 저장소에도 넣습니다(`flatpak { repository { url; gpgKey } }`). 정적 웹 서버에 그대로 올리는 디렉터리이며, 사용자는 그 안의 `.flatpakref` 로 설치하고 `flatpak update` 로 업데이트합니다 |
| 진짜 `.AppImage` 파일 | 별도 형식이 아닙니다. Velopack 패키저가 만듭니다(아래 참고) |
| Kotlin/Native 링크 CI 셀 | `extended-native-image.yml` 에서 실행(macOS arm64, Linux x64/arm64). 패키징 태스크는 아직 CI 에서 돌리지 않습니다 |

Velopack 이 모든 OS 의 직접 배포 형식을 만듭니다. `nativeDistributions { velopack { packId = "org.example.hello" } }` 를 적으면
`packageVelopack` 태스크(Kotlin/Native 앱은 `packageVelopackNative...`)가 생깁니다. Windows 는 `Setup.exe` 와 `.msi`, macOS 는 `.dmg`,
Linux 는 자동 업데이트되는 `.AppImage` 이고, 세 OS 모두 업데이트 피드(`releases.<channel>.json`, 전체와 델타 패키지)가 함께 나옵니다. `feedUrl` 에
지난 릴리스가 있는 주소를 적으면 델타 패키지를 만듭니다. 빌드하는 컴퓨터에는 .NET SDK 가 필요하고, 앱은 `main` 맨 앞에서 Velopack SDK 를
시작해야 합니다. `Setup.exe` 가 `--veloapp-...` 인자로 앱을 실행하고 끝나기를 기다리기 때문입니다. 소유자, 2026-10-05:

> [user] "윈도우는 Velopack으로 하자. NSIS랑 wix는 너무 별로야."

플러그인은 패키지와 업데이트 피드 산출물을 만듭니다. 설치된 앱을 업데이트하는 일은 플러그인의 몫이 아니며, 앱 개발자는 Velopack SDK 를 직접 씁니다. 소유자, 2026-10-05:

> [user] "업데이트 sdk 때문에 그런거면 그건 우리가 커버쳐줄 부분은 아닌거같아."

서명. `.dmg`, `.msi`, 설치용 `.exe` 는 서명 없이 설치되며 기본 배포 경로입니다. `.pkg` 와 `.msix` 는 스토어 형식으로, 스토어 제출(스토어가 다시 서명)이나 인증서가 있을 때를 위한 것입니다.

명령줄 프로그램은 다음과 같습니다.

> [user] "Cli 플러그인에는 확장자 .kexe랑 .exe가 맞지. .kexe에 서명하면 되고. .app이랑 .appimage는 gui 앱일때 하는게 맞는거같고 .msi 패키지는 너무 갔어"

명령줄 프로그램은 패키징하지 않습니다. 실행 파일이 곧 출력입니다. macOS 의 `.kexe` 는 기본으로 ad hoc 서명하고(링커의 서명을 유지하며, 링크 뒤에 파일을 고치면 다시 서명합니다), 인증서를 설정하면 Developer ID 로 서명합니다. 단독 파일에는 공증 티켓을 붙일 수 없으므로 공증은 zip 을 제출하는 선택 태스크입니다. JVM 출력은 업스트림의 `nativeDistributions` 형식을 그대로 씁니다.

### Windows 는 MSVC Build Tools 가 필요하다

Windows 실행 파일의 최종 링크는 두 네이티브 경로 모두 MSVC 의 것입니다. Windows 의 GraalVM native image 는
지금 MSVC 가 링크합니다. 모든 `mingwX64` 타깃도 최종 MSVC 실행 파일로 나갑니다. Kotlin/Native 는 MinGW 오브젝트를 만들고, 이를
MSVC 링커가 받아들이도록 고쳐 씁니다. 그다음 MSVC 링커가 Skia 와 창 C 계층(둘 다 MSVC 빌드)과 함께
링크합니다. MinGW 만 쓰는 경로는 없습니다. 소유자가 2026-10-05 에 정한 일입니다.

> [user] "Msvc 있어야 하는게 뭐 어때서? 나는 물어보는거잖아. Mingw 우회 구현을 넣지 마. Extended는 Mingw 타겟도 전부 최종 msvc 앱으로 나가도록 하면 되는거지 그냥."

MSVC 툴셋 v14.51 이상, `clang-cl`, Windows SDK 가 있는 Visual Studio Build Tools 를 설치합니다. Windows 의 GraalVM
native image 도 같은 툴셋이 필요합니다(아래).

Kotlin/Native 쪽은 **상태: 완료.** [#31](https://github.com/thisisthepy/compose-multiplatform-extended/pull/31) 부터
`org.thisisthepy.kotlin.native.desktop` 이 모든 `mingwX64` 실행 파일을 MSVC 로 링크하고, 빌드를 시작할 때 도구를 찾아
하나라도 없으면 설치 방법을 알려 주며 멈추고, 라이브러리가 klib 옆에 게시한 MSVC 쪽(Skia 와 컴파일해 넣은 ICU 데이터를
담은 mingwX64 용 skiko)을 함께 링크하므로 프로그램은 파일 하나입니다. `extended-kotlin-msvc` 워크플로가 Windows 에서
프로그램을 링크해 실행하고, 코어 포크의 `extended-publish-local` 워크플로가 게시된 저장소만으로 Compose 프로그램을
링크해 실행합니다.

### macOS 서명과 공증

Kotlin/Native `.app` 은 `signDistributableNative...` 가 서명합니다. `nativeDistributions.macOS.signing { identity = "..." }`
를 정하면 Developer ID 로, 아니면 ad hoc 으로 서명합니다(빌드한 기계에서 실행하기에는 충분합니다).
`notarizeDmgNative...` 는 `macOS.notarization { appleID, password, teamID }` 로 dmg 를 제출하고 티켓을
붙입니다. 자격 증명이 없으면 "Skipping notarization" 을 출력하고 성공하므로, Apple 자격 증명이 없는 CI 도 통과합니다.
태스크 전체와 Linux, Windows 선행 조건은
[`gradle-plugin-kn`](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/extended/gradle-plugin-kn/README.md)
에 있습니다.

## 실행 파일 하나: packageNativeImage

지금 `compose.desktop` 이 만드는 것은 Java 런타임을 옆에 담은 애플리케이션입니다.
`packageNativeImage` 는 대신 GraalVM native image 를 만듭니다. 파일 하나이고, 런타임이 없고, 시작할 때
풀어 놓는 것도 없습니다. AWT, JAWT, Skia 는 정적 아카이브에서 링크해 넣습니다. 단일 실행 파일은 이들을
별도 파일로 열 수 없기 때문입니다. 플랫폼별 구성 요소와 측정 결과는 디렉터리별 README 에 있습니다.
[extended/native-image/README.md](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/extended/native-image/README.md).

### 요구 사항

- **GraalVM 은 windowing 에 따라 다릅니다.** `windowing = Awt` 는 Liberica NIK 25 Full 이 필요합니다.
  이미지는 JDK 의 AWT 를 정적으로 링크하는데, 그럴 수 있는 것은 JDK 의 정적 아카이브를 함께 배포하는
  배포판뿐입니다. 아카이브가 없으면 태스크가 이 이유를 말하고 멈춥니다. NIK 25.0.4.1 로 측정했습니다.
  macOS 의 `windowing = AwtFree` 는 업스트림 GraalVM 25 (`graalvm-community-jdk-25`) 가 필요합니다.
  AppKit 창은 프로세스의 첫 스레드에서 호출을 받으므로 `main` 이 그 스레드에서 돌아야 하는데, Liberica
  NIK 는 macOS 에서 `-H:-RunMainInNewThread` 와 상관없이 `main` 을 새 스레드에서 돌립니다. 그렇게 빌드한
  이미지는 첫 창 호출에서 멈추므로, 태스크는 빌드 전에 NIK 를 거부하고 어떤 GraalVM 을 쓰면 되는지
  알려 줍니다. Linux 에서는 둘 다 됩니다.
- **정적 skiko 아카이브.** compose-multiplatform-core-extended 의
  `extended/skiko/build-skiko-static-jvm.sh` 로 같은 시스템에서 빌드합니다. 단일 실행 파일은 Skia 를
  파일에서 불러올 수 없습니다.
- **호스트가 곧 타깃입니다.** native-image 는 실행 중인 시스템용으로 빌드합니다. 그래서 Linux 는 Linux
  에서, Windows 는 Windows 에서 빌드합니다.
- **Linux x64:**
  [Linux probe 워크플로](https://github.com/thisisthepy/compose-multiplatform-extended/blob/extended/.github/workflows/native-image-linux-probe.yml)
  가 설치하는 X11, GL, fontconfig, freetype, dbus 개발 패키지.
- **Windows x64:**
  - x64 Native Tools Command Prompt 에서 (또는 `vcvars64.bat` 다음에) 실행합니다. 태스크가 MSVC
    라이브러리를 `LIB` 에서 찾고 `cl` 과 `dumpbin` 을 부르기 때문입니다.
  - MSVC 툴셋 14.51 이상. Skia 아카이브가 부르는 런타임 헬퍼 중 14.43 에 없는 것이 있어
    (`__std_find_first_of_trivial_pos_1`), 오래된 툴셋에서는 링크가 실패합니다. 지금은 그 실패가 빠진
    심볼 이름만 알려 줍니다. #8 이 병합되면 링크 전에 태스크가 이유를 말합니다.
  - skiko 아카이브를 위해 PATH 에 `clang-cl`. skiko 가 Windows 바인딩을 이것으로 컴파일하기
    때문입니다. `winget install LLVM.LLVM` 이나 Visual Studio 의 "C++ Clang Compiler for Windows"
    구성 요소로 설치합니다.

### 설정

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
        graalvmHome = "/path/to/liberica-nik-25-full"      // 또는 GRAALVM_HOME
        skikoStaticDirectory = file("/path/to/work/out/macos-arm64")
    }
}
```

`nativeImage { }` 블록의 속성은 다음과 같습니다.

| 속성 | 뜻 | 기본값 |
|---|---|---|
| `graalvmHome` | 이미지를 빌드할 GraalVM | `GRAALVM_HOME` |
| `skikoStaticDirectory` | `build-skiko-static-jvm.sh` 의 출력: `libskiko-static.a` (Windows 에서는 `skiko-static.lib`) 와 `skia/` | 필수 |
| `imageName` | 실행 파일 이름 | 애플리케이션의 패키지 이름 |
| `metadataDirectory` | `runNativeImageAgent` 가 쓰고 `packageNativeImage` 가 읽는 메타데이터 위치 | `src/main/native-image` |
| `buildArgs` | 플러그인 자신의 인자 뒤에 그대로 붙는 native-image 인자 (FFM 이라면 `--enable-native-access=ALL-UNNAMED`) | 없음 |
| `besideExecutable { }` | 실행 파일 옆에 있어야 하는 파일의 copy spec. `stageNativeImage` 가 실행 파일과 함께 `build/compose/native-image-staged/<app>` 에 배치합니다 | 배치하지 않음 |

[`extended/native-image/hello`](https://github.com/thisisthepy/compose-multiplatform-extended/tree/extended/extended/native-image/hello)
가 이렇게 설정한 완전한 프로젝트입니다.

### 실행

```sh
./gradlew runNativeImageAgent    # GraalVM 의 JVM 에서 애플리케이션을 실행하고 src/main/native-image 에 기록
./gradlew packageNativeImage     # build/compose/native-image/main/<name>
```

`runNativeImageAgent` 는 GraalVM 자신의 `java` 로 tracing agent 를 붙여 애플리케이션을 실행하고, 본
것을 `metadataDirectory` 에 합쳐 넣습니다. agent 는 정상 종료할 때 기록하므로, 애플리케이션을 강제로
끝내지 말고 닫아야 합니다. 새 클래스나 리소스에 닿는 변경을 했다면 다시 실행합니다. 이 디렉터리는
소스와 함께 둡니다. `packageNativeImage` 가 여기서 빌드하기 때문입니다.

라이브러리의 `META-INF/native-image` 메타데이터는 FFM 의 `foreign` 등록까지 포함해 native-image 가
라이브러리 jar 에서 직접 읽으므로, 이 블록에 따로 적을 것이 없습니다.

`packageNativeImage` 는 실행 파일 하나만 쓰고 옆에 아무것도 두지 않습니다. `besideExecutable` 에 파일을
적어도 마찬가지입니다. 그 파일은 별도의 staged 디렉터리로 가고, `packageApplication` 은 그 디렉터리를
만듭니다.

`packageNativeImage` 는 빌드 타입마다가 아니라 애플리케이션마다 한 번 등록됩니다. GraalVM 은 빌드 타입과 상관없이 이미지를 최적화하고, ProGuard 의
출력은 이미지를 분석할 대상이 아니기 때문입니다.

## Gradle 플러그인

플러그인은 이 포크 자신의 이름으로 배포합니다. JetBrains 의 `org.jetbrains.compose` 옆에 두어도 어느 한쪽이
다른 쪽을 대체하지 않게 하기 위해서입니다. 구현 클래스와 `compose { }` DSL 은 JetBrains 것 그대로라서,
기존 빌드는 `plugins { }` 줄만 바꿉니다.

- 플러그인 ID: `org.thisisthepy.compose` (마커
  `org.thisisthepy.compose:org.thisisthepy.compose.gradle.plugin`)
- 아티팩트: `org.thisisthepy.compose:compose-gradle-plugin`
- 버전: `<upstream version>-ext.<N>`. 기본값은 `1.13.0-rc01-ext.3` 입니다(`gradle-plugins/gradle.properties`).
  로컬 빌드는 `-ext.<N>-dev` 이고, probe 와 예제는 `1.13.0-rc01-ext.2-dev` 를 씁니다.
- 별칭(`compose.desktop.currentOs`, `compose.foundation`, `compose.material3` 등)은
  compose-multiplatform-core-extended 의 `org.thisisthepy.compose.*` 라이브러리를 `-Pcompose.version`
  과 `-Pcompose.material3.version`(`1.13.0-rc01-ext.3`, 로컬 Maven 저장소에만 있음)으로 가리킵니다.
  `compose("org.jetbrains.compose.ui:ui")` 도 포크의 좌표로 바뀝니다.
- JetBrains Compose 로 빌드된 라이브러리(JetBrains 의 lifecycle, navigation, 대부분의 서드파티
  Compose 라이브러리)도 포크 위에서 돕니다. 그런 라이브러리가 가리키는 `org.jetbrains.compose.<x>:<y>`
  중 포크가 배포하는 그룹(`runtime`, `ui`, `foundation`, `animation`, `material`, `material3`,
  `desktop`, 그리고 1.11 계열에 한해 `annotation-internal`, `collection-internal`. 포크는 1.13 부터 이 둘을 배포하지 않습니다)은 위 버전의 `org.thisisthepy.compose.<x>:<y>`
  로 해석됩니다. 그러지 않으면 Gradle 에게 둘은 다른 모듈이라 클래스패스에 Compose UI 가 두 벌 들어갑니다.
  JetBrains 만 배포하는 `material-icons-extended` 는 JetBrains 것을 그대로 씁니다(`material-icons-core` 는 1.13 부터 포크의 것). `gradle.properties` 에
  `org.thisisthepy.compose.substituteJetBrainsCompose=false` 를 두면 모든 JetBrains 모듈을 요청한 그대로 둡니다.
  이 치환은 라이브러리가 jar 인 곳(JVM, Android)에만 적용됩니다. Kotlin/Native, Wasm, JS 는 라이브러리가
  요청한 JetBrains 모듈을 그대로 둡니다. klib 은 컴파일 때의 모듈 이름으로 링크되는데 포크의 klib 이름은
  `org.thisisthepy.compose.*` 라서, JetBrains klib 으로 빌드된 라이브러리는 실행 중 `IrLinkageError` 로 실패합니다.
  (compose-multiplatform-core-extended [#431](https://github.com/thisisthepy/compose-multiplatform-core-extended/issues/431))
- components 와 Compose HTML 은 JetBrains 것을 업스트림 버전(`1.11.1`)으로 씁니다. core 포크가
  빌드하지 않기 때문입니다.
- 데스크톱 클래스패스에는 skiko-awt 가 하나, 포크의 것(`org.thisisthepy.compose.skiko:skiko-awt`)만
  들어갑니다. JetBrains 의 네이티브가 `org.jetbrains.skiko:skiko-awt` 에 다시 의존하는데, 플러그인이 둘을
  포크의 것으로 정리합니다. 의존성 호환성 검사는 포크의 skiko-awt 가 대신 받은 `org.jetbrains.skiko`
  요청을, 그 jar 가 빌드된 skiko 버전과 비교합니다.
- hot reload 의 개발 도구는 따로 뜨는 창이라, hot reload 가 빌드된 버전의 JetBrains Compose 로 돕니다.
  애플리케이션은 포크의 Compose 를 그대로 씁니다.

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

별칭이 가리키는 라이브러리는 Maven Central 에 있습니다. 아직 나오지 않은 빌드를 쓰려면 먼저 core 포크에서 배포합니다
(`extended/compose/publish-local.sh`, core 포크의
[Maven 좌표](https://github.com/thisisthepy/compose-multiplatform-core-extended/blob/extended/extended/README_ko.md#maven-좌표) 참고).

## GitHub Packages 의 개발 빌드

배포 워크플로를 `extended` 에서 `dev` 모드로 직접 실행하면(병합으로는 시작되지 않습니다. 조직의 워크플로는
모두 직접 실행합니다) 플러그인과 그 마커, 함께 있는 라이브러리를 GitHub Packages 에
`<deploy.version>-dev.<commit>.<core commit>` 으로 배포합니다. 앞은 이 저장소 병합 커밋의 앞 열
글자이고, 뒤는 플러그인의 별칭이 가리키는 core 포크 개발 빌드의 커밋입니다(예:
`1.13.0-rc01-ext.2-dev.0123456789.abcdef0123`). 그 core 빌드는 실행할 때 `core_commit` 입력으로
지정한 것이고(없으면 dev 실행은 실패합니다), core 포크의 개발 배포도 끝날 때마다 그 입력으로 자기를 가리키는 플러그인 개발 빌드를
시작합니다. 그래서 플러그인 개발 빌드는 늘 GitHub Packages 에 있는 Compose 라이브러리를 가리킵니다.
`.github/workflows/extended-publish.yml` 이 이 일을 하며, 올리기 전에 빌드를 검사합니다. 접미사 없는 포크
버전이 없는지, 모든 플러그인 ID 를 빌드만으로 적용할 수 있는지, 플러그인 안에 담긴 버전이 맞는지 봅니다.
서명은 하지 않습니다.

저장소는 `https://maven.pkg.github.com/thisisthepy/compose-multiplatform-extended` 이고, 라이브러리는
`https://maven.pkg.github.com/thisisthepy/compose-multiplatform-core-extended` 에 있습니다. GitHub
Packages 는 공개 패키지라도 Maven 다운로드마다 인증을 요구합니다. 배포한 저장소의 워크플로에서는
`packages: read` 를 준 `GITHUB_TOKEN` 으로 됩니다. 다른 저장소의 워크플로를 포함해 그 밖의 곳에서는
`read:packages` 범위의 개인 액세스 토큰(classic)을 씁니다. Maven 레지스트리에는 다른 저장소의
`GITHUB_TOKEN` 을 들여보내는 패키지별 접근 설정이 없기 때문입니다.

```kotlin
// settings.gradle.kts
// pluginManagement 은 스크립트의 나머지보다 먼저 평가되므로, 블록마다 저장소를 전부 적습니다.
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

원하는 core 빌드를 가리키는 플러그인 개발 빌드가 아직 없다면, 별칭 대신 라이브러리를 명시적인
`-dev.<core commit>` 좌표(`org.thisisthepy.compose.foundation:foundation:1.13.0-rc01-ext.2-dev.<core commit>`)
로 지정하고, 포크 라이브러리를 모두 같은 core 커밋으로 맞춥니다.
