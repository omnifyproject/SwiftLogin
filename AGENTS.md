# SwiftLogin: agent rules

SwiftLogin is a closed-source, subscription-based authentication and anti-bot plugin for Minecraft Paper servers. It must work on offline-mode (cracked) servers and on online-mode servers. Root package: `com.swiftlogin`.

Read `docs/ARCHITECTURE.md` and `docs/SECURITY.md` before writing code. The task list is in `docs/TASKS.md`. If a task prompt and these files disagree, stop and ask. Do not pick one silently.

## Compatibility contract

- Runtime: Paper and Paper forks (Purpur) from 1.18.2 up to 26.x. Spigot-only servers are not supported; the plugin must refuse to enable on them with a clear message.
- One jar for every version. Java bytecode target is 17 (`options.release = 17`). The jar runs on Java 17 (1.18 to 1.20.4), Java 21 (1.20.5 to 1.21.x) and Java 25 (26.1 and later).
- Compile against `io.papermc.paper:paper-api:1.18.2-R0.1-SNAPSHOT`. This is deliberate: an API that does not exist in 1.18.2 will not compile, which stops newer APIs from slipping in. Do not raise this version.
- No NMS, no `org.bukkit.craftbukkit`, no reflection into server internals. If a feature seems to need them, stop and report.
- `plugin.yml` uses `api-version: '1.18'`. Do not declare `folia-supported` until the Folia task is done.
- Java language level is 17: records, sealed types, text blocks and `instanceof` patterns are fine. Pattern-matching `switch`, virtual threads, sequenced collections and anything newer are not.

## Modules

- `core`: all logic that does not need the server. No `org.bukkit`, no `net.kyori`, no Paper imports. Everything here is unit-testable with plain JUnit.
- `platform-paper`: listeners, commands, messages, config loading, scheduler adapter, plugin entry point. Thin: decisions live in `core`.
- `api`: public interfaces and events for other plugins. Compile-only dependency on paper-api.

## Threading rules

- The main thread only touches the Bukkit API. Database access and password hashing never run on it.
- Bukkit objects (`Player`, `World`, ...) are never used from async threads. Go back to the main thread through `SchedulerAdapter`.
- `Bukkit.getScheduler()` and `BukkitScheduler` are used only inside the scheduler adapter implementation. Everything else goes through the adapter interface.
- Database work runs on the single-thread storage executor. Hashing runs on the bounded hash executor. See `docs/ARCHITECTURE.md`.

## Security rules (short form; full text in `docs/SECURITY.md`)

- Passwords are `char[]` inside our code and are zeroed after use. Never log, print, store or send a password or a hash anywhere.
- Hash with Argon2id only. No SHA-*, MD5, plain bcrypt or home-made schemes.
- Every SQL statement is a `PreparedStatement`. No string concatenation into SQL.
- Fail closed. If storage, config or hashing is broken, the player stays unauthenticated or is refused. Never fall back to "allow".
- A player with no auth state is unauthenticated. The default is deny.

## Code rules

- No empty `catch` blocks, no `printStackTrace()`. Log through the plugin logger with enough context to debug, without secrets.
- Time comes from an injected `java.time.Clock`. No `System.currentTimeMillis()` in `core`.
- No `TODO`, `FIXME` or stub methods left in delivered code. If something cannot be finished, say so in the report instead.
- Comments explain why, not what. No banner comments, no commented-out code, no emoji, no marketing words in comments, logs or messages.
- Javadoc on public API (`api` module and public `core` interfaces) only.
- Formatting is enforced by Spotless (google-java-format). Run `./gradlew spotlessApply` before finishing.
- New dependencies: pin an exact version (no `+`, `latest`, ranges), look the version up instead of guessing, relocate shaded libraries under `com.swiftlogin.libs.`, and list each one in the report with its reason.
- Every class in `core` that contains logic gets unit tests. Tests must not sleep for real time; use the injected clock or latches.

## How to work

1. Read the task prompt fully. Do only that task. Do not start the next one.
2. Touch only files the task needs. List any extra file you had to change, and why.
3. Do not run `git commit` or `git push`. The owner reviews and commits.
4. Run `./gradlew build` at the end (it includes Spotless and tests). Fix every failure you caused.
5. Do not write that a command passed unless you ran it and saw it pass. If you could not run something (no network, no server available), say exactly which step was not run.
6. If a requirement is unclear, or a decision affects security behavior, stop and ask. Do not guess.

## Report format (end of every task)

```
Task: <id and title>
Done: <what now works, 3 to 8 lines>
Files: <created / modified, one path per line>
Commands run: <command and the result you saw>
Not run: <anything you could not verify>
Deviations: <anything that differs from the prompt, with the reason; "none" if none>
Open questions: <anything the owner must decide; "none" if none>
```
