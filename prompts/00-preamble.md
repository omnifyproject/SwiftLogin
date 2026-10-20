Paste this block at the start of every task prompt.

```
Read AGENTS.md, docs/ARCHITECTURE.md and docs/SECURITY.md in this repository before you start. Work on the single task below and nothing else.

These limits apply to every task. They are repeated here because rule files are not always loaded:
- Compile target is paper-api 1.18.2, Java release 17. No NMS, no CraftBukkit classes, no reflection into server internals.
- No database access and no password hashing on the server main thread. Bukkit objects are used only on the main thread.
- Passwords are char[] and are zeroed after use. Never log or store passwords or hashes outside the password_hash column.
- Fail closed: when something is broken, the player stays unauthenticated or is refused.
- No TODO, FIXME, stubs or placeholder tests. No comments that restate the code.
- Pin exact dependency versions after looking them up. Do not guess versions.
- Do not run git commit or git push.
- Do not claim a command passed unless you ran it and saw the output. State what you could not run.
- Finish with the report format defined in AGENTS.md.
- If something is unclear or conflicts with the docs, stop and ask.
```
