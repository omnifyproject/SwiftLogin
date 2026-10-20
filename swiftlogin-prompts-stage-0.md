# Stage 0 prompts

Order: 0.1, 0.2, 0.3, 0.4, 0.5. Paste `00-preamble.md` before each prompt. Review and commit after each task.

---

## Task 0.1: Gradle multi-module skeleton

### Context
Empty repository except for `AGENTS.md`, `docs/` and `prompts/`. SwiftLogin is a Paper plugin built as three modules: `core`, `platform-paper`, `api`.

### Goal
A building multi-module Gradle project that produces one shaded plugin jar. No plugin code yet.

### Requirements
1. Gradle wrapper with the latest stable Gradle release that runs on JDK 21. Look the version up. Kotlin DSL for all build files.
2. `settings.gradle.kts`: `rootProject.name = "swiftlogin"`, include `core`, `platform-paper`, `api`. Add the Foojay toolchain resolver plugin (pinned) so toolchains download automatically.
3. `gradle/libs.versions.toml` with exact versions for: paper-api `1.18.2-R0.1-SNAPSHOT`, JUnit Jupiter, the Shadow plugin (`com.gradleup.shadow`), the Spotless plugin (declared now, configured in task 0.4), the run-paper plugin (declared now, configured in task 0.4). Look up current versions.
4. Root `build.gradle.kts` configures all subprojects: `java-library`, Java toolchain 21 for building, `options.release = 17`, `options.encoding = "UTF-8"`, compiler args `-Xlint:all` and `-Werror`, `useJUnitPlatform()` for tests, JUnit as `testImplementation`.
5. Repositories: Maven Central and `https://repo.papermc.io/repository/maven-public/`.
6. Module wiring:
   - `core`: no dependency on paper-api. Nothing else yet.
   - `api`: `compileOnly` paper-api.
   - `platform-paper`: `compileOnly` paper-api, `implementation` project(`:core`) and project(`:api`). Shadow plugin applied. The shadow jar is named `SwiftLogin-<version>.jar`, written to `platform-paper/build/libs/`, and `build` depends on it. Prepare relocation under `com.swiftlogin.libs.` (no libraries to relocate yet; leave a short comment saying where relocations go).
7. Project coordinates: group `com.swiftlogin`, version `0.1.0-SNAPSHOT`.
8. Add: `.gitignore` (build output, `.gradle`, `run/`, IDE files), `.editorconfig` (UTF-8, LF, 2-space indent for Java/Kotlin/YAML), and a `README.md` of at most 15 lines: what the project is, supported versions, `./gradlew build`.
9. Do not create placeholder classes or tests.

### Acceptance
- `./gradlew build` succeeds from a clean checkout.
- `./gradlew :platform-paper:shadowJar` produces `platform-paper/build/libs/SwiftLogin-0.1.0-SNAPSHOT.jar`.
- `./gradlew :core:dependencies --configuration compileClasspath` shows no paper-api and no bukkit artifact. Paste the relevant output in the report.
- Report the exact Gradle and plugin versions you pinned and where you found each.

---

## Task 0.2: Plugin bootstrap, scheduler adapter, Paper check

### Context
Task 0.1 is done. Read `AGENTS.md` for the compatibility contract (Paper 1.18.2 to 26.x, one jar, release 17).

### Goal
A plugin that loads and unloads cleanly on supported servers, refuses to run on non-Paper servers, and has one place that owns all Bukkit scheduling.

### Requirements
1. `platform-paper/src/main/resources/plugin.yml`, with values filled from Gradle (`processResources` expand): `name: SwiftLogin`, `main: com.swiftlogin.platform.paper.SwiftLoginPlugin`, `version`, `api-version: '1.18'`, `authors: [SwiftLogin]`, `description`. No commands yet.
2. `SwiftLoginPlugin extends JavaPlugin`. In `onEnable`: detect the server (see 4), refuse and self-disable with a clear severe log line if it is not Paper, create the scheduler adapter, log one startup line: `SwiftLogin <version> enabled on <server version string>, Java <feature version>`. In `onDisable`: cancel all scheduled tasks.
3. `scheduler/SchedulerAdapter` (interface) and `BukkitSchedulerAdapter`:
   - `Task runSync(Runnable)`: runs immediately if already on the main thread, otherwise schedules for the next tick.
   - `Task runSyncLater(Runnable, long delayTicks)`
   - `Task runSyncTimer(Runnable, long delayTicks, long periodTicks)`
   - `Task runAsync(Runnable)`
   - `boolean isMainThread()`
   - `void cancelAll()`
   - `Task` is a small interface with `cancel()`.
   - `BukkitScheduler` is referenced only inside `BukkitSchedulerAdapter`.
4. `ServerInfo` record with `bukkitVersion` (string), `javaFeatureVersion` (int, from `Runtime.version().feature()`), `paper` (boolean). Detect Paper by checking for a class that exists in paper-api 1.18.2 and in current Paper. Use `io.papermc.paper.event.player.AsyncChatEvent` after you confirm it is in the 1.18.2 API jar (inspect the jar and say so in the report). Detection must not throw.
5. `VersionParser`: pure function that reads a leading `major.minor[.patch]` out of a Bukkit version string (such as `1.21.4-R0.1-SNAPSHOT`) into a record, and returns `Optional.empty()` for anything it cannot read. It is used for logging only. No feature in the plugin may depend on the parsed version. Tests: `1.18.2-R0.1-SNAPSHOT`, `1.21.4-R0.1-SNAPSHOT`, `26.1.2-R0.1-SNAPSHOT`, a string with no digits, an empty string. Add paper-api as `testImplementation` only if a test needs it; this one should not.
6. Do not declare `folia-supported`. Folia support is a later task.

### Acceptance
- `./gradlew build` passes, including the VersionParser tests.
- `javap -v` on `SwiftLoginPlugin.class` inside the shadow jar shows `major version: 61`. Paste that line in the report.
- `plugin.yml` inside the jar contains the real version, not a placeholder.
- If you can start a server (see task 0.4 for the run tasks; until then download a Paper 1.21.x jar manually), report whether the plugin enables and prints the startup line. If you cannot, say so.

---

## Task 0.3: Configuration and messages

### Context
Tasks 0.1 and 0.2 are done.

### Goal
A validated, immutable configuration object and a message system with English and Indonesian files. Invalid configuration is reported as a list of errors; it does not produce a half-working plugin.

### Requirements
1. Bundled `config.yml` with exactly these keys and defaults, with a one-line comment above each key explaining it:

```yaml
config-version: 1
language: en
auth:
  login-timeout-seconds: 60
  reminder-interval-seconds: 10
  max-failed-attempts: 5
  require-password-confirmation: true
  name-pattern: "^[A-Za-z0-9_]{3,16}$"
  password:
    min-length: 8
    max-length: 64
  extra-allowed-commands: []
hashing:
  memory-kib: 19456
  iterations: 2
  parallelism: 1
  threads: 0
  queue-size: 32
storage:
  type: sqlite
  sqlite-file: accounts.db
privacy:
  store-ip: true
```

2. `SwiftLoginConfig`: immutable records mirroring the structure. `ConfigLoader.load(FileConfiguration)` returns either a valid config or a list of error strings, each naming the key path. It collects all errors; it does not stop at the first.
3. Validation rules:
   - `login-timeout-seconds` 10 to 600; `reminder-interval-seconds` 2 to 60 and smaller than the timeout; `max-failed-attempts` 1 to 20.
   - `name-pattern` must compile as a regex.
   - `password.min-length` 6 to 64; `max-length` at least min-length and at most 128.
   - `extra-allowed-commands`: list of strings; entries are lower-cased and stripped of a leading `/`.
   - `hashing.memory-kib` at least 8192; `iterations` at least 1; `parallelism` at least 1 and at most 16; `threads` 0 to 16 (0 means automatic); `queue-size` 1 to 1024.
   - `storage.type` must be `sqlite` in this version. `sqlite-file` must be a plain file name, no path separators, no `..`.
   - `language`: if no bundled or user file exists for it, this is a warning and `en` is used, not an error.
4. The config file on disk is never rewritten by the plugin. Missing keys fall back to the bundled defaults in memory. `saveDefaultConfig()` only when the file does not exist. If `config-version` in the file is lower than the bundled one, log a warning that new options may be missing.
5. Messages: bundled `lang/en.yml` and `lang/id.yml`; the plugin copies them to `plugins/SwiftLogin/lang/` if absent and never overwrites them. Keys are flat dotted strings. Placeholders look like `{name}`.
   - `MessageCatalog`: loads a language file, falls back to the bundled English file per key, and for a key missing everywhere returns the string `<missing: key>` and logs one warning per key. Unknown placeholders are left as written.
   - `MessageService`: renders a message into an Adventure `Component` using `LegacyComponentSerializer` with `&` color codes and hex colors, and sends it. First check the paper-api 1.18.2 jar for MiniMessage. Do not use MiniMessage unless it is present there; state in the report what you found.
   - Keys for this task: `prefix`, `error.unavailable`, `error.internal`. Later tasks add keys to both files.
6. Tests: every validation rule has a test with a failing and a passing value; catalog fallback; placeholder replacement; a test that `en.yml` and `id.yml` contain exactly the same key set (this test must keep passing for all later tasks).
7. The plugin loads the config in `onEnable` and exposes the result. If validation fails, log every error at SEVERE and keep the failure for task 0.5. Do not disable the plugin here.

### Acceptance
- `./gradlew build` passes.
- Show the ConfigLoader output for a config with three different mistakes in one report line each.

---

## Task 0.4: Formatting, test servers, CI

### Context
Tasks 0.1 to 0.3 are done.

### Goal
One command per target Minecraft version that starts a test server with the plugin installed, plus formatting and CI checks.

### Requirements
1. Spotless with google-java-format for all Java sources, `trimTrailingWhitespace` and `endWithNewline`. `./gradlew spotlessCheck` is part of `check`. Run `spotlessApply` once so the code is clean.
2. Configure the run-paper plugin in `platform-paper` with three tasks:
   - `run118`: Minecraft 1.18.2, Java 17 launcher
   - `run121`: the latest 1.21.x release available from the Paper downloads API (look it up and pin it)
   - `run26`: the latest 26.1.x release available from the Paper downloads API (look it up and pin it), Java 25 launcher
   Each uses its own directory `run/<task name>`, depends on `shadowJar`, installs the shaded jar as a plugin, accepts the EULA through `-Dcom.mojang.eula.agree=true`, runs `--nogui`, and starts with `online-mode=false` (write `server.properties` before first start only if it does not exist).
3. `.github/workflows/build.yml`: runs on push and pull request, JDK 21 (Temurin), Gradle setup action, `./gradlew build`, uploads the shadow jar as an artifact. If the repository will not be on GitHub, tell me and skip this item.
4. `docs/COMPATIBILITY.md`: a table with columns Paper version, Java, Result, Date, Notes and rows for 1.18.2, 1.20.4, the pinned 1.21.x, the pinned 26.1.x. Result stays `not tested` until someone tests it. Do not fill it in speculatively.
5. `CHANGELOG.md` with an `Unreleased` section in Keep a Changelog layout.

### Acceptance
- `./gradlew build` passes with Spotless active.
- `./gradlew tasks --group run paper` (or the correct group name) lists the three run tasks.
- For each of the three run tasks, report whether the server actually started in your environment and whether the plugin printed its startup line. If the environment has no network or cannot run servers, say that and stop; do not claim success.

---

## Task 0.5: Fail-closed guard and runtime requirements

### Context
Tasks 0.1 to 0.4 are done. Read the "Failure behavior" section of `docs/SECURITY.md`.

### Goal
When initialization or configuration fails, the server stays protected: nobody can join, and the log says why.

### Requirements
1. `guard/FailClosedGuard` (a `Listener`): on `AsyncPlayerPreLoginEvent` at `LOWEST`, disallow with `KICK_OTHER` and the message `error.unavailable`; also deny on `PlayerLoginEvent` at `LOWEST` as a second layer. Messages may be unavailable when the guard is needed, so keep a hard-coded English fallback string in code.
2. `RuntimeRequirements.check()` returns the list of required classes that are missing from the running server: `org.sqlite.JDBC`, `org.apache.logging.log4j.core.Logger`, `net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer`. Missing classes are logged at SEVERE by name.
3. `onEnable` flow: Paper check (from 0.2); then runtime requirements; then config validation; then (later tasks) component initialization. Any failure after the Paper check, including an unexpected `Throwable`, logs the cause and installs the guard. The plugin stays enabled. The guard also kicks players who are already online (use the scheduler adapter).
4. Once the guard is installed, no other listener, command or task of the plugin may be registered.
5. Update `docs/ARCHITECTURE.md` with a short "startup" section describing this flow.

### Acceptance
- `./gradlew build` passes.
- Run the three servers if you can. In each log, report: the plugin enabled, `RuntimeRequirements.check()` returned empty or listed what is missing. If `org.sqlite.JDBC` is missing on any version, stop and report which one. Do not shade a driver on your own; the owner decides.
- Add a section "Stage 0 manual checks" to `docs/COMPATIBILITY.md` for the owner, with these steps: start a server with a valid config and confirm a client can connect; set `hashing.memory-kib: 1`, restart, confirm the log lists the error and a client is refused with the generic message; restore the config.
