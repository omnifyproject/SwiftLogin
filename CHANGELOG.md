# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Multi-module Gradle build (`core`, `platform-paper`, `api`) targeting Java 17 and Paper 1.18.2 API.
- Plugin bootstrap with Paper platform detection and `ParsedVersion` parsing.
- Scheduler adapter interface and Bukkit scheduler implementation.
- Validated immutable configuration system (`SwiftLoginConfig`, `ConfigLoader`).
- Message catalogs with English (`en.yml`) and Indonesian (`id.yml`) translations and Adventure component rendering.
- Spotless code formatting with google-java-format.
- Test server tasks (`run118`, `run121`, `run26`) via run-paper plugin.
- Continuous integration GitHub Actions workflow (`.github/workflows/build.yml`).
- Fail-closed guard (`FailClosedGuard`) refusing logins and kicking online players upon initialization/configuration failure.
- Runtime requirements verification (`RuntimeRequirements`) for SQLite JDBC, Log4j2, and Adventure legacy serializer.
- Stage 0 manual testing instructions in compatibility documentation.
- Account models (`Account`, `NewAccount`) and lowercase root-locale `NameNormalizer`.
- SQLite storage repository (`SqliteAccountRepository`) with schema version 1 migrations and WAL mode.
- Single-threaded asynchronous `StorageExecutor` on `swiftlogin-storage` thread.
- Argon2id password hashing and constant-time verification (`Argon2idHasher`, `PhcFormat`).
- Bounded asynchronous hashing service (`HashService`) with saturation defense and password zeroing.
- Relocation of Bouncy Castle dependency to `com.swiftlogin.libs.bouncycastle`.
- Username regex validator (`NameValidator`) and password complexity policy (`PasswordPolicy`).
- Core account management service (`AccountService`) with sealed result models for registration, authentication, password changing, unregistration, and admin management.
- Single in-flight operation concurrency control per player name key with immediate `Busy` handling.
- Automatic asynchronous password rehashing upon Argon2id parameter changes during player login.
- Injected `Clock` support and zeroing of password `char[]` buffers in all execution branches.
- Authentication state enum (`AuthState`) and thread-safe `AuthStateRegistry` in `core`.
- Command gating filter (`CommandGate`) in `platform-paper` permitting only login/register variants and configured extra commands.
- Pre-login restriction listener (`RestrictionListener`) cancelling movement, chat, commands, block/item interactions, inventory, vehicles, and damage for unauthenticated players.
- Rate-limited restriction prompt notifications (`restriction.must-login`, `restriction.must-register`) throttled to once every 3 seconds.
- Component initialization wiring in `SwiftLoginPlugin` for `SqliteAccountRepository`, `StorageExecutor`, `HashService`, `AccountService`, and `PlayerAuthCoordinator`.
- Player commands (`/register`, `/login`, `/logout`, `/changepassword`, `/unregister`) and admin command (`/swiftlogin`) with argument validation and secure password handling.
- Consecutive failed login attempt tracking (`FailedAttemptTracker`) with configurable threshold disconnection.
- Dynamic administrative configuration and message catalog reloading with server restart warnings for immutable backend settings.
- Shadow JAR minimization reducing bundle size from ~7.15 MB to ~627 KB while preserving relocated Bouncy Castle Argon2id functionality.
- Connection name reservation registry (`NameReservations`) mapping normalized player names to connection UUIDs to prevent simultaneous connections with duplicate names.
- Complete join lifecycle listeners (`PreLoginListener`, `JoinQuitListener`) featuring regex username validation, 5-second asynchronous account registration lookup with 30-second cache TTL, fail-closed reservation cleanup on denied logins at MONITOR priority, and reload disconnection handling during plugin enable.
- Periodic authentication session auditor (every 20 ticks) dispatching configurable periodic login/register reminder prompts and kicking unauthenticated players upon timeout.
- Command confidentiality Log4j2 filter (`CommandLogFilter`, `SensitiveCommandMatcher`) intercepting and suppressing console logging of authentication commands carrying plaintext passwords.
- Public developer API (`SwiftLoginApi`, `SwiftLoginProvider`, `Bukkit.getServicesManager()`) with full Javadoc.
- Authentication event (`PlayerAuthenticatedEvent`) fired on the main thread with `AuthMethod` (`LOGIN`, `REGISTER`, `FORCED`).
- Comprehensive configuration reference documentation (`docs/CONFIGURATION.md`) covering all keys, ranges, defaults, and reloadability.
- Manual verification testing suite and checklist (`docs/MANUAL_TESTS.md`).
- Administrative `/slogin` command alias inheriting `swiftlogin.admin` permission.
- Log confidentiality filter extension in `SensitiveCommandMatcher` recognizing `slogin` and `swiftlogin:slogin` changepassword executions.
- Dedicated pure `AdminTabCompleter` providing sorted case-insensitive completion for subcommands, online players, unauthenticated players, and empty completion for passwords and unauthorized senders.


