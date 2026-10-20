# SwiftLogin Configuration Reference

This document describes all configuration settings in `config.yml`, their default values, validation ranges, and reload behavior.

The configuration is located at `plugins/SwiftLogin/config.yml`. It can be reloaded at runtime using `/swiftlogin reload`. Settings that require a full server restart are noted in the table below and will display a notice if modified during reload.

---

## Configuration Settings

| Key | Default | Allowed Range / Format | Restart Required | Description |
|---|---|---|---|---|
| `config-version` | `1` | Integer (`>= 1`) | No | Specification version for configuration file migration. |
| `language` | `en` | Existing language code (`en`, `id`, etc.) | No | Active language code corresponding to `plugins/SwiftLogin/lang/<lang>.yml`. Falls back to `en` if missing. |
| `auth.login-timeout-seconds` | `60` | `10` to `600` | No | Maximum time in seconds an unauthenticated player has to log in or register before being kicked. |
| `auth.reminder-interval-seconds` | `10` | `2` to `60` (must be `< login-timeout-seconds`) | No | Frequency in seconds between repeated authentication reminder prompts sent to unauthenticated players. |
| `auth.max-failed-attempts` | `5` | `1` to `20` | No | Maximum failed `/login` attempts allowed before the player is disconnected for brute-force prevention. |
| `auth.require-password-confirmation` | `true` | `true` or `false` | No | When enabled, `/register` requires confirming the password as a second argument (`/register <password> <confirm>`). |
| `auth.name-pattern` | `^[A-Za-z0-9_]{3,16}$` | Valid Java Regular Expression | No | Regular expression that username must match upon pre-login. |
| `auth.password.min-length` | `8` | `6` to `64` | No | Minimum allowable length in characters for player passwords. |
| `auth.password.max-length` | `64` | `min-length` to `128` | No | Maximum allowable length in characters for player passwords. |
| `auth.extra-allowed-commands` | `[]` | List of string command names | No | Additional commands unauthenticated players are permitted to execute (e.g. `help`, `rules`). |
| `hashing.memory-kib` | `19456` | `>= 8192` (KiB) | **Yes** | Argon2id memory cost in kibibytes (default: 19 MiB). |
| `hashing.iterations` | `2` | `>= 1` | **Yes** | Argon2id time cost (number of iterations over memory). |
| `hashing.parallelism` | `1` | `1` to `16` | **Yes** | Argon2id lanes / degree of parallelism. |
| `hashing.threads` | `0` | `0` to `16` | **Yes** | Dedicated hashing thread pool size. `0` detects available CPU cores automatically. |
| `hashing.queue-size` | `32` | `1` to `1024` | **Yes** | Bounded queue capacity for pending hash jobs before rejecting requests with busy status. |
| `storage.type` | `sqlite` | `sqlite` | **Yes** | Database storage backend type. Currently SQLite is supported. |
| `storage.sqlite-file` | `accounts.db` | Filename without `/`, `\`, or `..` | **Yes** | SQLite database file relative to `plugins/SwiftLogin/`. |
| `privacy.store-ip` | `true` | `true` or `false` | **Yes** | When disabled, IP addresses are omitted from database records (stored as `NULL`). |

---

## Reload Behavior

When `/swiftlogin reload` (or `/slogin reload`) is executed by an admin with `swiftlogin.admin`:
1. `config.yml` is parsed and validated against the rules above.
2. If any validation error occurs:
   - The reload is aborted.
   - The previous valid configuration remains active.
   - All validation errors are displayed to the sender in console/chat.
3. If validation succeeds:
   - Language files are refreshed and the new `MessageCatalog` takes effect immediately.
   - Dynamic settings under `auth.*` take effect immediately.
   - If settings under `hashing`, `storage`, or `privacy` were changed, a message lists those sections and informs the sender that a server restart is required to apply them.
