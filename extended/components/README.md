# components-resources for the fork's Compose

JetBrains publishes `org.jetbrains.compose.components:components-resources` built against its own
Compose. Its klibs (JS, Wasm, iOS, macOS) depend on JetBrains' Compose klibs by name, so an
application on this fork's Compose that used it had Compose twice: the JS and Wasm links stopped
with `IrPropertySymbolImpl is already bound`, and a native binary carried both.

This build compiles the same sources against the fork's Compose and publishes
`org.thisisthepy.compose.components:components-resources` at the Compose version. The plugin's
`compose.components.resources` names it, and a request for JetBrains' module is resolved as it
on every platform (`gradle-plugins/compose/.../internal/jetBrainsComposeOnFork.kt`).

- Nothing is copied: the project's folder is upstream's `components/resources/library`, and
  `resources.gradle.kts` here is used as its build file. The build output goes to
  `extended/components/build`.
- `resources.gradle.kts` repeats the targets and the source set tree of upstream's
  `components/resources/library/build.gradle.kts`. When a merge from upstream changes that file,
  change this one with it.
- The klib keeps JetBrains' unique name, `components.resources:library`.
- Targets are upstream's: desktop (JVM), Android, iosArm64, iosSimulatorArm64, macosArm64, JS and
  Wasm. Upstream has no Linux or Windows native target for it, so neither has this.

```
components/gradlew -p extended/components publishToMavenLocal
```

`-Pcompose.version=<version>` builds against another Compose than
`gradle-plugins/gradle.properties` names. The Apple targets are built on macOS only.
`-Pcomponents.without=js,wasmJs` leaves targets out, for a Compose that has no variant for them:
any of `js`, `wasmJs`, `iosArm64`, `iosSimulatorArm64` and `macosArm64`.
