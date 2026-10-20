# Stage 1 prompts

Order: 1.1, 1.2, 1.3, 1.4, 1.5, 1.6, 1.7. Paste `00-preamble.md` before each prompt. Review and commit after each task. Stage 0 must be accepted first.

Each task that adds player-visible text adds the keys to both `lang/en.yml` and `lang/id.yml`. The key-parity test from task 0.3 must keep passing.

---

## Task 1.1: Account model, repository, SQLite, migrations, storage executor

### Context
Read `docs/ARCHITECTURE.md` sections "Identity", "Data model", "Storage interface", "Threads".

### Goal
Persistent accounts in SQLite behind an interface, with versioned migrations and a single-thread executor that owns the connection. All in `core`.

### Requirements
1. `Account` record: id, nameLower, realName, passwordHash, registeredAt (epoch ms), registeredIp (nullable), lastLoginAt (nullable), lastIp (nullable). `NewAccount` record for inserts. `NameNormalizer.toKey(String)` returns the name lower-cased with `Locale.ROOT`.
2. `AccountRepository extends AutoCloseable` with the methods listed in `docs/ARCHITECTURE.md`. Blocking, to be called from the storage executor only. Say that in the Javadoc.
3. `SqliteAccountRepository(Path databaseFile)`:
   - Uses `java.sql` only. Load the driver with `Class.forName("org.sqlite.JDBC")`; if that fails, throw `StorageException` with a message saying the SQLite driver is missing from the server. Do not add sqlite-jdbc as a runtime dependency of the plugin (the server provides it). Add it as `testRuntimeOnly` in `core`, pinned.
   - Opens one connection. Applies `PRAGMA journal_mode=WAL`, `synchronous=FULL`, `foreign_keys=ON`, `busy_timeout=5000`.
   - Runs migrations at open using `PRAGMA user_version`. Schema version 1 is the table and index in `docs/ARCHITECTURE.md`. Each migration runs in one transaction. If the database's `user_version` is higher than the plugin's latest, throw `StorageException`.
   - `insert` uses `INSERT ... ON CONFLICT(name_lower) DO NOTHING` and returns whether a row was added.
   - Every statement is a `PreparedStatement` with bound parameters.
4. `StorageException` is unchecked and carries the cause.
5. `StorageExecutor`: owns the repository and a single daemon thread named `swiftlogin-storage`. `submit(Callable<T>)` returns a `CompletableFuture<T>` that completes exceptionally with `StorageException` on failure. `close()` stops accepting work, waits up to 10 seconds, then closes the repository on its own thread.
6. Tests (JUnit `@TempDir`, real SQLite): insert then find; second insert with same `name_lower` returns false and keeps the first row; `Steve` and `steve` collide; update hash; record login; delete; delete of a missing name returns false; migrating a fresh file sets `user_version` to 1; opening a file with `user_version` 99 fails; ten concurrent `submit` calls from different threads all complete and leave consistent data.

### Acceptance
- `./gradlew :core:test` and `./gradlew build` pass.
- In the report, name the SQLite JDBC version used by the tests and say whether you saw any warnings.

---

## Task 1.2: Argon2id hashing service

### Context
Read `docs/SECURITY.md`, section "Password hashing", completely. Parameters, format and failure behavior there are fixed.

### Goal
Hash, verify and rehash-detect passwords with Argon2id, bounded so that a flood of login attempts cannot exhaust the server.

### Requirements
1. Add Bouncy Castle (`bcprov-jdk18on`, newest stable, pinned) to `core` as `implementation`. Use only `org.bouncycastle.crypto.generators.Argon2BytesGenerator` and `org.bouncycastle.crypto.params.Argon2Parameters`. Do not register a JCA provider.
2. `HashParams` record: memoryKib, iterations, parallelism, saltLength (16), hashLength (32). The constructor checks structure only (memory at least 8 times parallelism, positive values). The configuration floors are enforced elsewhere (task 0.3), so tests can use tiny values.
3. `PhcFormat`: `encode(params, salt, hash)` and `decode(String)` returning `Optional<ParsedHash>`. Decode accepts only `argon2id`, `v=19`, and rejects parameters above these ceilings: memory 262144 KiB, iterations 20, parallelism 16. This stops a tampered database from making the server allocate gigabytes. Base64 without padding.
4. `PasswordHasher` interface (blocking): `String hash(char[] password)`, `boolean verify(char[] password, String phc)`, `boolean needsRehash(String phc)`. `Argon2idHasher` implements it with a `SecureRandom` for salts. `verify` returns false for malformed input and never throws for bad data. It compares with `MessageDigest.isEqual`. Convert `char[]` to UTF-8 bytes for hashing and zero the byte array in a `finally` block.
5. `HashService` wraps a `PasswordHasher` and a bounded `ThreadPoolExecutor` (core = max = configured threads, `ArrayBlockingQueue` of the configured size, `AbortPolicy`). Methods `hash(char[])` and `verify(char[], String)` return `CompletableFuture<Outcome<T>>` where `Outcome` is a sealed interface with `Ok(value)`, `Busy`, `Error(Throwable)`. When the queue is full the future completes at once with `Busy`. The service takes ownership of the `char[]` and zeroes it when the work ends, including the rejected case. Document that in the Javadoc. Thread count 0 means `clamp(availableProcessors / 2, 1, 4)`. `close()` shuts the pool down.
6. Shadow configuration in `platform-paper`: relocate `org.bouncycastle` to `com.swiftlogin.libs.bouncycastle`; exclude `META-INF/*.SF`, `META-INF/*.DSA`, `META-INF/*.RSA`; enable `minimize()` only if hashing still works afterwards, which you must show (see acceptance).
7. Tests: hash then verify true; wrong password false; same password hashed twice gives different strings; `needsRehash` true after a parameter change and false otherwise; malformed and truncated PHC strings give false without exceptions; decode rejects `argon2i`, `argon2d`, `v=16` and over-ceiling parameters; the password array is all zeros after `HashService` finishes, after a rejection, and after an error; `Busy` appears when a blocking stub occupies the only worker and the only queue slot (use latches, no sleeps). If you can fetch the Argon2id test vector from RFC 9106 section 5.3, add it as a test. If you cannot, say so and do not invent a vector.

### Acceptance
- `./gradlew build` passes.
- `unzip -l platform-paper/build/libs/SwiftLogin-*.jar` shows relocated Bouncy Castle classes and no `org/bouncycastle/` entries at the top level. Paste the evidence.
- Report the jar size, and the time one hash takes with the default parameters on your machine (measure once, print it; do not assert on it).
- Show that hashing works from the shaded jar. If you cannot run a server, write a throwaway main class outside the repo that loads the shaded classes and calls hash and verify, run it, and delete it.

---

## Task 1.3: Account service

### Context
Tasks 1.1 and 1.2 are done. Read `docs/SECURITY.md` ("Password hashing" rules, "Failure behavior").

### Goal
All register, login, change-password and unregister logic in `core`, with explicit result types and no Bukkit.

### Requirements
1. `NameValidator` (regex from config). `PasswordPolicy`: min/max length, no whitespace, not equal to the name (case-insensitive). `check(name, char[])` returns an `Optional` of an enum `PasswordIssue` (`TOO_SHORT`, `TOO_LONG`, `CONTAINS_WHITESPACE`, `SAME_AS_NAME`). The result never contains the password.
2. `AccountService` methods, each returning a `CompletableFuture` that never completes exceptionally (unexpected errors become `Failure`). All take ownership of password arrays and zero them:
   - `register(name, ip, password)` -> `RegisterResult`: `Success`, `InvalidName`, `PasswordRejected(issue)`, `AlreadyRegistered`, `Busy`, `Failure`
   - `login(name, ip, password)` -> `LoginResult`: `Success`, `NotRegistered`, `WrongPassword`, `Busy`, `Failure`
   - `changePassword(name, oldPassword, newPassword)` -> `ChangeResult`: `Success`, `NotRegistered`, `WrongPassword`, `PasswordRejected(issue)`, `Busy`, `Failure`
   - `unregister(name, password)` -> `UnregisterResult`: `Success`, `NotRegistered`, `WrongPassword`, `Busy`, `Failure`
   - `adminSetPassword(name, newPassword)`, `adminDelete(name)`, `isRegistered(name)`, `info(name)` returning `Optional<AccountInfo>` (real name, registered at, last login at, last IP).
   Result types are sealed interfaces with records.
3. Behavior:
   - Register: validate name, check policy, then look up the account first and return `AlreadyRegistered` without hashing if it exists, then hash, then insert. If the insert reports a duplicate, return `AlreadyRegistered`.
   - Login: find, verify, and on success record the login time and IP (store the IP only if the `store-ip` setting is on, otherwise store null). If `needsRehash` is true, rehash and update the stored hash. A failure to record the login or to rehash is logged and does not fail the login.
   - One in-flight operation per name key at a time. A second call for the same key while one is running returns `Busy` immediately.
   - A `Busy` from the hash service is returned as `Busy`. A `StorageException` becomes `Failure`.
   - Time comes from an injected `Clock`.
4. Tests with an in-memory fake `AccountRepository` and a real `Argon2idHasher` using tiny parameters (memory 64, iterations 1, parallelism 1): every result of every method; case-variant names resolve to one account; the in-flight rule; rehash after a parameter change; a login still succeeds when `recordLogin` throws; `store-ip=false` stores null; password arrays are zeroed in every path.

### Acceptance
- `./gradlew build` passes.
- Paste the list of test names in the report.

---

## Task 1.4: Auth state and pre-login restrictions

### Context
Read `docs/SECURITY.md`, section "Unauthenticated players". Default is deny.

### Goal
A registry of player auth states in `core`, and a listener in `platform-paper` that blocks everything an unauthenticated player could do.

### Requirements
1. `core`: `AuthState` enum (`UNAUTHENTICATED_NEW`, `UNAUTHENTICATED_REGISTERED`, `AUTHENTICATED`) and `AuthStateRegistry` backed by a `ConcurrentHashMap<String, AuthState>` keyed by name key. Methods: `set(key, state)`, `get(key)` returning `Optional`, `isAuthenticated(key)` (true only for an explicit `AUTHENTICATED`), `remove(key)`. Unit tests, including thread-safety with a parallel stress test.
2. `platform-paper`: `CommandGate` is a pure class with `boolean isAllowed(String rawCommandLine)`. It lower-cases, strips leading slashes and whitespace, takes the first token, and allows only `login`, `l`, `register`, `reg`, the same four prefixed with `swiftlogin:`, plus the configured `extra-allowed-commands`. Anything else, including an empty string, is not allowed. Unit tests for: leading slash, double slash, uppercase, surrounding whitespace, namespaced form, a command that merely starts with `login` (such as `loginx`), empty input, extra allowed commands.
3. `RestrictionListener` cancels, for a player whose name key is not authenticated, at `EventPriority.LOWEST` with `ignoreCancelled = false`:
   - `PlayerMoveEvent` when x, y or z changed (head rotation is allowed)
   - both `io.papermc.paper.event.player.AsyncChatEvent` and `org.bukkit.event.player.AsyncPlayerChatEvent`
   - `PlayerCommandPreprocessEvent` unless `CommandGate` allows it
   - `BlockBreakEvent`, `BlockPlaceEvent`, `PlayerBucketEmptyEvent`, `PlayerBucketFillEvent`
   - `PlayerInteractEvent`, `PlayerInteractEntityEvent`, `PlayerArmorStandManipulateEvent`, `PlayerShearEntityEvent`, `PlayerFishEvent`, `PlayerBedEnterEvent`, `PlayerEditBookEvent`, `SignChangeEvent`
   - `InventoryOpenEvent`, `InventoryClickEvent`, `InventoryDragEvent`, `PlayerDropItemEvent`, `EntityPickupItemEvent`, `PlayerItemConsumeEvent`, `PlayerSwapHandItemsEvent`
   - `VehicleEnterEvent`
   - `EntityDamageEvent` where the victim is such a player, `EntityDamageByEntityEvent` where the damager is such a player, `EntityTargetEvent` where the target is such a player, `FoodLevelChangeEvent` for such a player
   If an event class does not exist in the 1.18.2 API, the build will tell you. Do not work around it with reflection; report it.
4. When a chat message or a command is blocked, send the player `restriction.must-login` (or `restriction.must-register` depending on their state), at most once every 3 seconds per player, using the injected clock.
5. Wire the registry into the plugin. Nothing sets players to `AUTHENTICATED` yet; that is task 1.5.

### Acceptance
- `./gradlew build` passes.
- In the report, list each event class you handled, grouped as above, and any you could not.

---

## Task 1.5: Player and admin commands

### Context
Tasks 1.1 to 1.4 are done. Read `docs/SECURITY.md` ("Command secrecy", "Brute force").

### Goal
Working `/register`, `/login`, `/logout`, `/changepassword`, `/unregister` and the admin command, backed by `AccountService`.

### Requirements
1. `plugin.yml` commands:
   - `register` (alias `reg`): `/register <password> [confirm]`
   - `login` (alias `l`): `/login <password>`
   - `logout`
   - `changepassword` (alias `changepass`): `/changepassword <old> <new>`
   - `unregister`: `/unregister <password>`
   - `swiftlogin`: admin command with permission `swiftlogin.admin`, default op
   Player commands have no permission requirement.
2. Behavior:
   - `/register`: only for `UNAUTHENTICATED_NEW`. If `require-password-confirmation` is true, the confirm argument is required and must equal the password (compare with `Arrays.equals`, then zero both). On success: state becomes `AUTHENTICATED`, success message. Registered players are told to use `/login`; authenticated players are told they are already logged in.
   - `/login`: only for `UNAUTHENTICATED_REGISTERED`. On success: `AUTHENTICATED`. On `WrongPassword`: increment the failed-attempt counter; at `max-failed-attempts` kick with `auth.too-many-attempts`.
   - `/logout`: authenticated players return to `UNAUTHENTICATED_REGISTERED`.
   - `/changepassword`, `/unregister`: authenticated players only. After `unregister` the player's state becomes `UNAUTHENTICATED_NEW` and they get the register prompt.
   - Admin subcommands: `reload`, `info <player>`, `unregister <player>`, `changepassword <player> <new>`, `forcelogin <player>` (online players only; sets `AUTHENTICATED`). Admin commands work on names of offline players where it makes sense (`info`, `unregister`, `changepassword`).
   - `reload` re-reads `config.yml` and the language files. If validation fails, keep the previous configuration and print every error to the sender. Values under `hashing`, `storage` and `privacy` need a restart; if they changed, tell the sender which ones and that they are not applied. Components that read `auth.*` values take a `Supplier<SwiftLoginConfig>`.
3. A `PlayerAuthCoordinator` in `platform-paper` is the one place that changes a player's state, resets the failed-attempt counter, and (in task 1.6) manages timeouts. `FailedAttemptTracker` is a pure class with unit tests.
4. Command handlers: turn arguments into `char[]` once, pass them to the service (which zeroes them), and handle the future by returning to the main thread through `SchedulerAdapter` before sending messages, changing state or kicking. Map every result to a message: `Busy` -> `error.busy`, `Failure` -> `error.internal`, never an exception text.
5. Tab completion: password commands return an empty list. `/swiftlogin` completes subcommand names, and player names where a player is expected.
6. Add all message keys to `en.yml` and `id.yml`. Write natural Indonesian, not a literal translation.
7. Tests: `FailedAttemptTracker`; argument-count and confirmation logic as pure functions; a test that no message template contains the placeholders `{password}` or `{hash}`.

### Acceptance
- `./gradlew build` passes.
- If you can run a server, report the output of `/swiftlogin info` for a registered test account. Without a client you cannot send `/register`; say so and leave the command checks to the manual test list in task 1.7.

---

## Task 1.6: Join flow, name reservation, timeout, command log filter

### Context
Read `docs/ARCHITECTURE.md` section "Player flow" and `docs/SECURITY.md` sections "Identity and sessions", "Command secrecy", "Failure behavior".

### Goal
The full connection lifecycle: validate and reserve the name, put the player into the right state, remind and time out unauthenticated players, and keep passwords out of the server log.

### Requirements
1. `core`: `NameReservations` maps name key to the UUID of the connection that holds it. Methods `reserve(key, uuid)` (false if taken), `isReserved(key)`, `release(key, uuid)` (only releases if the UUID matches), `holder(key)`. Unit tests, including concurrent `reserve` calls where exactly one wins.
2. `PreLoginListener`:
   - `AsyncPlayerPreLoginEvent`: validate the name against the configured pattern (`error.invalid-name`); refuse if the key is reserved (`error.already-online`); look up whether the account exists with `accountService.isRegistered(name)` and wait up to 5 seconds. On timeout or any exception, log a warning with the player name and exception class (no stack trace spam) and refuse with `error.unavailable`. Store the result in a short-lived cache (expires after 30 seconds, using the clock) so the join step can read it.
   - `PlayerLoginEvent` at `HIGHEST`: if the result is `ALLOWED`, call `reserve`; if that fails, disallow with `error.already-online`. A second handler at `MONITOR`: if the final result is not `ALLOWED` and this connection holds the reservation, release it. Neither handler may change anything else.
3. `JoinQuitListener`:
   - `PlayerJoinEvent` at `LOWEST`: take the cache entry. If missing, kick with `error.session-lost` (fail closed). Otherwise set the state (`UNAUTHENTICATED_REGISTERED` or `UNAUTHENTICATED_NEW`) and start the auth session in `PlayerAuthCoordinator`.
   - `PlayerQuitEvent`: remove the state, release the reservation, end the session.
4. `PlayerAuthCoordinator` gains the auth session: one repeating task on the scheduler adapter (every 20 ticks) walks the pending players, sends the prompt (`prompt.login` or `prompt.register`) every `reminder-interval-seconds`, and kicks with `auth.timeout` after `login-timeout-seconds`. All time comes from the clock. Players who authenticate or quit are removed from the pending set. All kicks run on the main thread.
5. Plugin enable: any player already online (this happens after `/reload` or a plugin manager) is kicked with `error.reload`. Log one line saying how many.
6. Log filter:
   - `SensitiveCommandMatcher` (pure, no Log4j imports): given a formatted log message, returns true if it records a player command whose first token (case-insensitive, optional `/`, optional `swiftlogin:` prefix) is `login`, `l`, `register`, `reg`, `changepassword`, `changepass`, `unregister`, or the `swiftlogin` command with subcommand `changepassword`. It looks for the vanilla text `issued server command:`. Unit tests with at least: each alias, uppercase, namespaced form, `/swiftlogin changepassword Steve x`, `/swiftlogin info Steve` (not sensitive), `/gamemode creative` (not sensitive), a chat line containing the word login (not sensitive), a null or empty message.
   - `CommandLogFilter` is a Log4j2 `AbstractFilter` attached to the root logger (`LogManager.getRootLogger()`, check `instanceof org.apache.logging.log4j.core.Logger`). It must override every `filter(...)` overload that carries a message (`LogEvent`, `String`, `Object`, `Message`) and return `DENY` when the matcher says the message is sensitive, `NEUTRAL` otherwise. It must never throw. Add and remove it in `onEnable` and `onDisable`. Add `log4j-core` as `compileOnly`, pinned to a release at or above 2.17.1; the server provides it at runtime.
7. Add the message keys (`error.invalid-name`, `error.already-online`, `error.session-lost`, `error.reload`, `auth.timeout`, `prompt.login`, `prompt.register`) to both language files.

### Acceptance
- `./gradlew build` passes.
- Explain in the report, in at most 10 lines, how you made sure a reservation cannot leak when another plugin denies the login after our handler ran.
- State plainly which parts you could not exercise without a Minecraft client.

---

## Task 1.7: Public API, events, documentation, stage acceptance

### Context
Tasks 1.1 to 1.6 are done.

### Goal
A small public API for other plugins, complete documentation, and a manual test list for the owner to run with real clients.

### Requirements
1. `api` module:
   - `SwiftLoginApi` interface: `boolean isAuthenticated(Player)`, `boolean isAuthenticated(String name)`, `CompletableFuture<Boolean> isRegistered(String name)`.
   - `SwiftLoginProvider.get()` returns the instance or throws `IllegalStateException` when the plugin is not enabled or the guard is active. The plugin also registers it with the Bukkit `ServicesManager`.
   - `com.swiftlogin.api.event.PlayerAuthenticatedEvent` (not cancellable, fired on the main thread right after the state becomes `AUTHENTICATED`) with `getPlayer()` and `getMethod()`; `AuthMethod` enum `LOGIN`, `REGISTER`, `FORCED`. Javadoc on everything public in this module.
   - `platform-paper` implements the interface and fires the event from `PlayerAuthCoordinator`.
2. `docs/CONFIGURATION.md`: every key, its default, its allowed range, whether a change needs a restart. Generated by reading the code, not from memory.
3. Update `README.md`, `docs/ARCHITECTURE.md` (anything that changed during the stage), `docs/TASKS.md` (statuses), `CHANGELOG.md`.
4. `docs/MANUAL_TESTS.md`: a checklist for the owner, run with a real client against the three test servers from task 0.4. Each item has the steps and the expected result. Cover at least:
   - register with and without confirmation; password too short; password containing a space; password equal to the name
   - login with the right password; wrong password five times (kick); `/logout` then login again
   - `Steve` registers, then `steve` joins: must be the same account
   - a second client joins with the name of an online player: refused, the first player is not kicked
   - name outside the pattern: refused
   - login timeout: kicked after the configured time
   - every restriction: move, chat, command, break, place, interact, open inventory, drop, pick up, take damage, mob targeting
   - the console and `latest.log` contain no password after `/login`, `/register`, `/changepassword`, `/unregister`, `/swiftlogin changepassword`
   - `/changepassword` then relog with the new password; `/unregister` then register again
   - make `accounts.db` read-only, restart, try to join: refused with the generic message; restore
   - set an invalid config value, restart: guard active, join refused, error visible in the log
   - `/reload` with a player online: the player is kicked
   - hash cost: with default parameters, 20 clients sending `/login` at once do not freeze the server tick (report TPS)
   - another plugin reads `SwiftLoginProvider.get().isAuthenticated(player)` correctly
5. Final checks and report: `./gradlew build` from clean; list the shadow jar contents summary (relocations, size); list every dependency added in stage 1 with its version.

### Acceptance
- `./gradlew build` passes from a clean checkout.
- The report lists the manual tests you were able to run yourself and those left to the owner.
