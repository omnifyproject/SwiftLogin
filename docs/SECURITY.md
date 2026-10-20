# Security decisions

These decisions are fixed. A task may not weaken them. If one looks wrong, stop and report instead of changing it.

## Password hashing

- Algorithm: Argon2id, version 0x13, through Bouncy Castle's lightweight API (`Argon2BytesGenerator`). Not the JNA-based `argon2-jvm`: native libraries break across platforms.
- Default parameters: memory 19456 KiB (19 MiB), iterations 2, parallelism 1, salt 16 random bytes (`SecureRandom`), output 32 bytes. These match the OWASP minimum recommendation for Argon2id. They are configurable, with floors enforced in config validation: memory >= 8192 KiB, iterations >= 1, parallelism >= 1.
- Stored format: PHC string, `$argon2id$v=19$m=<kib>,t=<iter>,p=<par>$<salt-b64>$<hash-b64>`, base64 without padding. The parameters live inside the string so they can change without a schema change.
- Verification recomputes the hash with the parameters read from the stored string and compares with `MessageDigest.isEqual` (constant time). A malformed stored string makes verification return false. It never throws to the caller.
- After a successful login, if the stored parameters differ from the configured ones, rehash and store the new hash. A failure of this rehash must not fail the login.
- No pepper in v1.
- Password rules (config): min length 8, max length 64 (hard ceiling 128), no whitespace (command arguments are split on spaces), not equal to the player name (case-insensitive). A common-password blacklist is added in stage 2.
- Passwords are `char[]` from the command handler downward and are overwritten with zeros in a `finally` block after hashing or verification. Strings received from Bukkit's command API cannot be wiped; that limit is accepted, but do not create further copies.

## Command secrecy

- The server logs player commands. `/login secret` must never reach the console or `latest.log`. A Log4j2 filter attached to the root logger drops those lines (task 1.6). The matching logic is a pure function with unit tests.
- Password commands return no tab-completion suggestions.

## Identity and sessions

- Accounts are keyed by lower-cased name (see ARCHITECTURE.md).
- A second connection using a name that is already online or reserved is refused. The existing player is never kicked by the newcomer. Vanilla would kick the existing player; on an offline-mode server that lets anyone throw a victim off the server just by joining with their name.
- Name check happens twice: in `AsyncPlayerPreLoginEvent` (early, cheap) and in `PlayerLoginEvent` on the main thread (authoritative, closes the race between two simultaneous connections).
- Name format (config): default `^[A-Za-z0-9_]{3,16}$`.

## Unauthenticated players

Everything not explicitly allowed is blocked. Allowed before login: head rotation, the login/register commands (and their aliases), receiving messages. Everything else is cancelled. Unauthenticated players take no damage and are not targeted by mobs. The restriction listener cancels at `EventPriority.LOWEST` so that other plugins see the event as already cancelled.

## Failure behavior

- Storage unreachable, timeout, or unexpected exception during pre-login: refuse the connection with a generic message.
- Storage failure during `/login` or `/register`: tell the player to try again later, keep them unauthenticated.
- Hash queue full: tell the player the server is busy, keep them unauthenticated.
- Invalid config or failed initialization: the plugin stays enabled and installs a guard that refuses every login with a generic message until the problem is fixed (task 0.5). A disabled auth plugin on an offline-mode server means everyone can join as anyone, so "disabled" is not an acceptable failure state.

## Brute force (stage 1 minimum, stage 2 full)

- Stage 1: kick after N wrong passwords on one connection (default 5). Only one auth command per name in flight at a time.
- Stage 2: per-name and per-IP lockout with backoff, persisted audit log.

## Privacy

- `last_ip` and `registered_ip` are stored only when `privacy.store-ip` is true (default true). When false, store NULL.
- Logs contain player names and events, never passwords, hashes or full command lines of auth commands.

## Admin

- Permission `swiftlogin.admin` (default: op) guards every admin subcommand.
- Admin password changes follow the same hashing path as player changes.
