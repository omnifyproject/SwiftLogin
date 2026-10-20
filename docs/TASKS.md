# Tasks

Status: `todo`, `doing`, `done`. Update the status of a task when it is finished and accepted.

## Stage 0: foundation

| ID | Task | Status |
|---|---|---|
| 0.1 | Gradle multi-module skeleton | done |
| 0.2 | Plugin bootstrap, scheduler adapter, Paper check | done |
| 0.3 | Config loading and messages | done |
| 0.4 | Formatting, test servers per version, CI | done |
| 0.5 | Fail-closed guard and version-matrix verification | done |

## Stage 1: core auth

| ID | Task | Status |
|---|---|---|
| 1.1 | Account model, repository, SQLite, migrations, storage executor | done |
| 1.2 | Argon2id hashing service | done |
| 1.3 | Account service (register, login, change, unregister) | done |
| 1.4 | Auth state registry and pre-login restrictions | done |
| 1.5 | Player and admin commands | done |
| 1.6 | Join flow, name reservation, timeout, command log filter | done |
| 1.7 | Public API, events, documentation, stage acceptance | done |

## Stage 2: account security

2.1 Session and auto-login (IP + timeout) · 2.2 Per-name and per-IP lockout with backoff · 2.3 Accounts-per-IP limit · 2.4 Password blacklist and extra policy · 2.5 Audit log

## Stage 3: anti-bot

3.1 Connection rate limiting · 3.2 Name pattern and client-brand checks · 3.3 IP reputation (VPN/proxy/datacenter) with allowlist · 3.4 Limbo/challenge area · 3.5 Movement and gravity challenge · 3.6 Captcha (map or chat code) · 3.7 Risk scoring engine and presets · 3.8 Attack mode (automatic tightening)

## Stage 4: premium and name protection

4.1 Mojang name lookup with cache · 4.2 Block premium-name impersonation · 4.3 Premium auto-login (handshake-level or proxy) · 4.4 Velocity module

## Stage 5: advanced

5.1 TOTP 2FA · 5.2 Discord confirmation for new locations · 5.3 MySQL/MariaDB storage · 5.4 Folia scheduler adapter and `folia-supported` · 5.5 PlaceholderAPI · 5.6 Importers (AuthMe, nLogin, OpeNLogin hashes)

## Stage 6: release

6.1 Documentation and presets · 6.2 License/subscription verification · 6.3 Closed beta · 6.4 Distribution and update channel
