# SwiftLogin Manual Verification Test Suite

This document provides a manual test checklist for verifying SwiftLogin with real Minecraft clients on Paper servers (1.18.2, 1.21.11, and 26.x).

---

## Test Environment Setup
- Test servers available via Gradle targets:
  - `.\gradlew.bat :platform-paper:run118` (Paper 1.18.2)
  - `.\gradlew.bat :platform-paper:run121` (Paper 1.21.11)
  - `.\gradlew.bat :platform-paper:run26` (Paper 26.x / latest)
- Ensure the server starts with default `config.yml` and language files.

---

## Checklist

### 1. Registration Flow & Validation
- [ ] **1.1 Register without Confirmation (when disabled)**
  - *Setup*: Set `auth.require-password-confirmation: false` and run `/swiftlogin reload`.
  - *Steps*: Join as a new player `PlayerOne`. Execute `/register MyPassword123`.
  - *Expected*: Registration succeeds; player transitions to authenticated state and can move/chat freely.
- [ ] **1.2 Register with Confirmation (when enabled)**
  - *Setup*: Set `auth.require-password-confirmation: true` and run `/swiftlogin reload`.
  - *Steps*: Join as a new player `PlayerTwo`. Execute `/register MyPassword123 MyPassword123`.
  - *Expected*: Success message displayed; player is authenticated.
- [ ] **1.3 Register Password Mismatch**
  - *Steps*: Execute `/register PassWord123 DifferentPass123`.
  - *Expected*: Registration rejected with error message saying passwords do not match.
- [ ] **1.4 Password Too Short**
  - *Steps*: Execute `/register 123 123` (length < 8).
  - *Expected*: Registration rejected with error stating minimum password length is 8 characters.
- [ ] **1.5 Password Containing Whitespace**
  - *Steps*: Execute `/register "pass word" "pass word"`.
  - *Expected*: Registration rejected with error stating passwords must not contain whitespace.
- [ ] **1.6 Password Equal to Username**
  - *Steps*: Log in as `Steve` and execute `/register Steve Steve`.
  - *Expected*: Registration rejected with error stating password cannot be identical to username.

---

### 2. Login Flow & Security Controls
- [ ] **2.1 Correct Password Login**
  - *Steps*: Disconnect and reconnect as registered player `PlayerTwo`. Execute `/login MyPassword123`.
  - *Expected*: Login succeeds; restrictions are lifted immediately.
- [ ] **2.2 Wrong Password Lockout (Brute Force Protection)**
  - *Steps*: Reconnect as `PlayerTwo`. Enter incorrect password `/login WrongPass` 5 times in succession.
  - *Expected*: On the 5th failed attempt, the player is kicked with message `auth.too-many-attempts`.
- [ ] **2.3 Voluntary Logout**
  - *Steps*: While authenticated, execute `/logout`.
  - *Expected*: Player state changes to unauthenticated; restrictions are re-applied; prompted to log in. Log in again with `/login MyPassword123` to verify restoration of authenticated state.

---

### 3. Case Insensitivity & Identity Resolution
- [ ] **3.1 Username Casing Persistence**
  - *Steps*: Register player as `Steve`. Disconnect. Join with client named `steve` or `STEVE`.
  - *Expected*: Server prompts for `/login` (not `/register`). Entering the password registered by `Steve` logs the player in successfully.

---

### 4. Connection Concurrency & Name Reservation
- [ ] **4.1 Duplicate Connection Refusal**
  - *Steps*: Connect client A with username `OnlinePlayer`. While client A is online, attempt to connect client B with the same username `OnlinePlayer` (or `onlineplayer`).
  - *Expected*: Client B connection is refused with `error.already-online`. Client A remains online and undisturbed.

---

### 5. Name Validation Patterns
- [ ] **5.1 Disallowed Characters or Length**
  - *Steps*: Attempt to connect with an invalid username, e.g. `Bad$Name` or `AB` (length < 3).
  - *Expected*: Connection refused during pre-login with `error.invalid-name`.

---

### 6. Session Timeout & Reminders
- [ ] **6.1 Login Timeout Enforcement**
  - *Steps*: Join as an unauthenticated player and remain idle without entering credentials.
  - *Expected*: Periodic reminder messages (`prompt.login` or `prompt.register`) appear every 10 seconds. After 60 seconds (or configured `login-timeout-seconds`), player is disconnected with `auth.timeout`.

---

### 7. Unauthenticated Restrictions Matrix
- [ ] **7.1 Movement**: Attempt to walk, jump, or fall -> position is cancelled (player snaps back). Head pitch/yaw rotation is allowed.
- [ ] **7.2 Chat**: Send chat messages -> message cancelled, player receives reminder (throttled to at most once per 3s).
- [ ] **7.3 Commands**: Execute unauthorized commands (e.g. `/help`, `/gamemode creative`) -> command cancelled; allowed commands (`/login`, `/register`, etc.) execute normally.
- [ ] **7.4 Block Interactions**: Attempt to break blocks, place blocks, or use buckets -> cancelled.
- [ ] **7.5 Entity & World Interactions**: Right-click chests, doors, NPCs, armor stands, or shears -> cancelled.
- [ ] **7.6 Inventory Operations**: Open inventory, click/drag items, swap hands (`F`), or drop items (`Q`) -> cancelled.
- [ ] **7.7 Pickup & Consumption**: Walk over dropped items or eat food -> cancelled.
- [ ] **7.8 Vehicles & Beds**: Right-click boats/minecarts/beds -> cancelled.
- [ ] **7.9 Combat & Damage**: Unauthenticated player cannot deal damage, cannot take damage from environmental sources or mobs, and mobs do not target the player. Hunger bar does not deplete.

---

### 8. Log Confidentiality (Zero Password Leakage)
- [ ] **8.1 Console & File Log Secrecy**
  - *Steps*: Execute the following commands in game:
    - `/register SecretP@ss123 SecretP@ss123`
    - `/login SecretP@ss123`
    - `/changepassword SecretP@ss123 NewSecret456`
    - `/swiftlogin changepassword PlayerOne AdminAssigned999`
    - `/slogin changepassword PlayerOne AdminAssigned999`
    - `/unregister NewSecret456`
  - *Expected*: Inspect server console and `logs/latest.log`. None of the passwords appear anywhere in the logs. Command log filter silences vanilla `issued server command` lines for sensitive authentication commands.

---

### 9. Credential Modification & Unregistration
- [ ] **9.1 Password Change**
  - *Steps*: Authenticated player runs `/changepassword OldPass NewPass`. Reconnect and log in with `NewPass`.
  - *Expected*: Login with `NewPass` succeeds; login with `OldPass` fails.
- [ ] **9.2 Self Unregistration**
  - *Steps*: Authenticated player runs `/unregister CurrentPass`.
  - *Expected*: Account is deleted from database; player state transitions to `UNAUTHENTICATED_NEW` and receives registration prompt. Player can immediately register anew.

---

### 10. Fail-Closed Resilience (Storage & Config Outages)
- [ ] **10.1 Database Access Failure**
  - *Steps*: Stop server. Mark `plugins/SwiftLogin/accounts.db` as read-only (`attrib +r accounts.db` or file permissions). Start server and attempt to join.
  - *Expected*: Pre-login lookup or connection fails closed; player is disconnected with `error.unavailable`. No exception spam in console. Restore permissions afterwards.
- [ ] **10.2 Broken Configuration**
  - *Steps*: Edit `config.yml` with invalid values (e.g. `auth.login-timeout-seconds: 999999`). Restart server.
  - *Expected*: Plugin installs `FailClosedGuard`, logs severe configuration validation errors, and denies all player connections with unavailable notice.

---

### 11. Safe Reload Handling
- [ ] **11.1 Online Players Kick on Reload**
  - *Steps*: Have players connected online. Execute `/reload` or restart the plugin.
  - *Expected*: All online players are disconnected with message `error.reload` to prevent session desynchronization.

---

### 12. Hashing Performance & TPS Stability
- [ ] **12.1 Concurrent Hash Load**
  - *Steps*: Using a load testing tool or 20 concurrent clients, simultaneously issue `/login <password>`.
  - *Expected*: Server TPS remains steady (does not dip below 19.5 TPS). Main thread is not blocked because Argon2id runs in the dedicated bounded thread pool. If queue saturates, surplus requests safely receive `error.busy`.

---

### 13. Public API Integration
- [ ] **13.1 Third-Party Plugin Query**
  - *Steps*: Call `SwiftLoginProvider.get().isAuthenticated(player)` or `Bukkit.getServicesManager().load(SwiftLoginApi.class).isAuthenticated(player)` from another plugin before and after `/login`.
  - *Expected*: Returns `false` before authentication and `true` immediately after. `PlayerAuthenticatedEvent` is caught by registered listeners with the expected `AuthMethod`.
