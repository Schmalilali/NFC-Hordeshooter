# NFC-Hordeshooter – Technical Documentation

**Version:** `0.3.1-alpha` · **Package:** `com.example.nfc_hordeshooter` · **Platform:** Android (Kotlin, Jetpack Compose, Material 3) · **SDK:** `minSdk = 24`, `compileSdk = 37`, `targetSdk = 37`

---

## 1. Project Overview & Structure

**NFC-Hordeshooter** is a Skylanders-inspired 2D roguelike horde-shooter built purely with Android platform APIs (`android.nfc`, Jetpack Compose, Material 3, Compose `Canvas`) and zero third-party runtime dependencies.

Instead of storing characters or save files inside the app, **every playable character lives directly on a physical NFC tag** (archetype, character name, and highscore). Each run starts from the tag's base archetype stats and uses temporary **in-round armor-piece leveling** that resets when the run ends, writing only a newly beaten highscore back onto the NFC tag.

### Package & File Structure

| Layer | Files (`app/src/main/java/com/example/nfc_hordeshooter/...`) | Responsibility |
| :--- | :--- | :--- |
| **NFC** | `nfc/NfcTagCodec.kt` | Compact UTF-8 codec (`v1\|<archetypeKey>\|<name>\|<highscore>`), delimiter/control-character sanitization, strict validation, and 144-byte payload cap. |
| **NFC** | `nfc/NfcTagReader.kt` | Reads NDEF `RTD_TEXT` (UTF-8/UTF-16) and `text/plain` records via `Tag` I/O or `Intent`; classifies tags as `Success`, `BlankOrUnconfiguredTag`, `InvalidData`, or `ReadInterrupted`. |
| **NFC** | `nfc/NfcTagWriter.kt` | Writes and formats NDEF character tags (`Ndef` and `NdefFormatable`), enforces overwrite confirmation, checks tag capacity/writability, and verifies tag UID before updating highscores. |
| **Data** | `data/CharacterArchetype.kt` | Defines the 3 playable archetypes (`CYBER_RANGER`, `IRON_VANGUARD`, `VOLT_STRIKER`), base combat stats, colors, and strict `fromTagKey()` lookup. |
| **Data** | `data/CharacterProfile.kt` | Defines `TagCharacter` (`tagUidHex`, `archetype`, `name`, `highscore`, `isWritable`) representing the tag-backed character in memory. |
| **Game** | `game/HordeGameModels.kt` | Immutable simulation state (`HordeGameState`, `PlayerEntity`, `EnemyEntity`, `ProjectileEntity`, `AttackEffect`, `RunArmorSlot`). |
| **Game** | `game/HordeGameEngine.kt` | Pure-Kotlin simulation loop: movement, 3 archetype attack kits, 3 enemy AIs, time-based enemy HP/score scaling, XP/level-up pausing, and run-only armor upgrades. |
| **Game** | `game/HordeArenaCanvas.kt` | Responsive `Canvas` renderer (`600f` logical short side), vector sprite drawing, directional rotation, dash telegraphs, enemy HP bars, and dynamic `46.dp` virtual touch stick. |
| **UI & Host** | `MainActivity.kt` | Owns `NfcAdapter` lifecycle, `ReaderRoute` state routing (`Scan`, `Create`, `UpdateHighscore`, `Disabled`), one-shot NFC intent handling, rotation state persistence, and navigation. |
| **UI & Host** | `ui/state/ScanUiState.kt` | UI state models (`ScannerMode`, `NfcScanStatus`, `CharacterCreatorState`, `ScanUiState`). |
| **UI & Host** | `ui/screens/ScanScreen.kt` | Scanner UI, blank-tag shortcut, 3-step In-App Character Creator, overwrite confirmation card, and build-gated debug test picker (`demo` build only). |
| **UI & Host** | `ui/screens/GameScreen.kt` | Active run HUD (HP bar, XP bar, run armor ranks, tag highscore), `LevelUpOverlay`, and `GameOverOverlay` with tag-save prompt. |
| **UI & Host** | `ui/components/EquipmentIcons.kt` | Maps `CharacterArchetype` and `RunArmorSlot` to vector assets in `app/src/main/res/drawable/`. |
| **Build & Config** | `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml` | Semantic versioning (`0.3.0-alpha`), `debug` vs `demo` APK variants, NFC permission/feature declarations, and `NDEF_DISCOVERED` intent filter. |

### Versioning & Build Variants (`app/build.gradle.kts`)

The project uses `MAJOR.MINOR.PATCH-alpha`:
- **Major (`0`):** `0` during alpha; `1+` for full release.
- **Minor (`3`):** Major feature/system updates (e.g., `0.2.0-alpha` introduced tag-only storage & creator; `0.3.0-alpha` added in-round armor leveling & enemy HP scaling).
- **Patch (`1`):** Minor gameplay/UX updates and bug fixes (`0.3.1-alpha`: highscore commit fix, NFC tag deletion, and `debug` vs `release` APK split).

Two installable APK variants are configured using `BuildConfig.ALLOW_DEMO_CHARACTER_PICKER`:
1. **`debug`** (`NFC-Hordeshooter-0.3.1-alpha-debug.apk`, `com.example.nfc_hordeshooter.debug`): `ALLOW_DEMO_CHARACTER_PICKER = true` — includes all NFC programming features (scan, create tag, highscore write, delete tag data) **plus** an in-app no-NFC character picker and test-data reset for testing. Installs side-by-side with the release build.
2. **`release`** (`NFC-Hordeshooter-0.3.1-alpha-release.apk`, `com.example.nfc_hordeshooter`): `ALLOW_DEMO_CHARACTER_PICKER = false` — strictly requires physical NFC tags (no way to play without a tag), while retaining **Create Tag**, NFC highscore updates, and **Delete Tag Data**.

---

## 2. NFC Architecture & Lifecycle (Deep Dive)

### 2.1 Tag-Only Persistence Model
- There is **no** local character database (`SharedPreferences` or SQLite) in the app.
- There is **no** automatic UID-to-character fallback or hash-based character generation: scanning an unconfigured tag never invents a character in code.
- Characters live solely as NDEF data on the physical tag and exist in memory (`TagCharacter`) only for the active session (persisted across Android configuration changes via `onSaveInstanceState`).

### 2.2 Compact NDEF Payload Format & Storage Requirements

`NfcTagCodec` serializes each character into a single compact UTF-8 text record:

```text
v1|<archetypeKey>|<name>|<highscore>
```

Example:
```text
v1|cyber_ranger|Blaze|1280
```

| Field | Rules & Limits |
| :--- | :--- |
| `version` | Must match `"v1"`. Any other version is rejected (`null`). |
| `archetypeKey` | Strict match against `cyber_ranger`, `iron_vanguard`, or `volt_striker` (`CharacterArchetype.fromTagKey`). |
| `name` | Sanitized by stripping ISO control characters and `\|`, trimmed, capped at `MAX_NAME_LENGTH = 24`. Defaults to `archetype.displayName` if empty on decode. |
| `highscore` | Non-negative `Int` (`>= 0`). |

**Tag Memory Footprint:**
- **Encoded text payload:** Typically **22–49 bytes** for standard ASCII names (longest prefix `v1|iron_vanguard||` is 18 bytes + up to 24 name bytes + highscore digits). Hard codec limit is `MAX_PAYLOAD_BYTES = 144`.
- **NDEF `RTD_TEXT` (`"en"`) wrapper overhead:** **+7 bytes** (4-byte NDEF short-record header + 1-byte status byte + 2-byte language code `"en"`).
- **Total NDEF message size:** **~30–56 bytes** in typical use.
- **Recommended Tags:** **NTAG213** (144 bytes usable memory) fits comfortably; **NTAG215** (504 bytes) and **NTAG216** (888 bytes) provide ample headroom for future expansion. Ultra-small tags like NTAG210 (~48 bytes) are too small for longer names.

### 2.3 Tag Reading & Blank-Tag Routing (`NfcTagReader`)

`NfcTagReader` exposes two entry points:
- **`readTag(tag: Tag)`** (called on Reader Mode's background thread): Connects to `Ndef.get(tag)`, reads `ndef.ndefMessage`, captures `ndef.isWritable` and `formatTagId(tag.id)`, and closes in `finally`. If `Ndef.get(tag)` is `null` but `NdefFormatable.get(tag)` is non-null, it classifies the tag as `BlankOrUnconfiguredTag`.
- **`readIntent(intent: Intent?)`** (called in `onCreate` / `onNewIntent` without blocking tag I/O): Extracts `EXTRA_NDEF_MESSAGES` (or `cachedNdefMessage`) and `EXTRA_TAG` from `ACTION_NDEF_DISCOVERED`, `ACTION_TECH_DISCOVERED`, or `ACTION_TAG_DISCOVERED`.

Supported NDEF record types (`extractTextFromRecord`):
1. `TNF_WELL_KNOWN` + `RTD_TEXT` (parsed via `parseRtdTextPayload` supporting both UTF-8 and UTF-16 encodings).
2. `TNF_MIME_MEDIA` with MIME type `text/plain`.

Four explicit read outcomes (`NfcReadResult`):
- `Success(character)`: Valid `TagCharacter` decoded; loads onto `ScanScreen` and enables **Start Game**.
- `BlankOrUnconfiguredTag(tagUidHex)`: Empty NDEF, `NdefFormatable`, or missing text records; updates `ScanUiState` to `BLANK_TAG_DETECTED`, showing a **"Blank tag detected — Create character on this tag"** shortcut button straight into the Character Creator.
- `InvalidData(message)`: Unsupported tag tech, corrupt NDEF formatting, or non-matching payload text.
- `ReadInterrupted(message)`: Tag pulled away during `ndef.connect()` / `ndef.ndefMessage` (`IOException` or `SecurityException`).

### 2.4 Tag Writing, Formatting & Overwrite Protection (`NfcTagWriter`)

Because this is an open-source app, users do not need pre-written tags or external NFC apps. `NfcTagWriter` runs synchronously on `ReaderCallback`'s background thread and supports two write operations:

1. **In-App Character Creation (`writeNewCharacter`)**
   - **Pre-formatted tags (`Ndef`):** Verifies `ndef.isWritable` and `message.toByteArray().size <= ndef.maxSize`. If `allowOverwrite == false`, it reads existing records first—if a valid `TagCharacter` is already present, it aborts with `TagAlreadyHasCharacter(existingCharacter)` so `ScanScreen` prompts the user to **Confirm** or **Cancel** before overwriting.
   - **Factory-blank tags (`NdefFormatable`):** Calls `formatable.format(message)` to format the tag as NDEF and write the character in one step.
   - **On Success:** Automatically loads the newly created `TagCharacter` (`highscore = 0`) into `ScanUiState` in `SCAN` mode so the player can immediately tap **Start Game**.

2. **Highscore Persistence (`updateHighscore`)**
   - Triggered after Game Over only if `runScore > character.highscore` and `character.isWritable == true`.
   - **UID Verification & Atomic Commit:** Compares `formatTagId(tag.id)` against `expectedTagUidHex` (returning `WrongTag` if another tag is tapped) and only commits the new highscore to `activeCharacter` / `scanUiState` after `NfcWriteResult.Success`.

3. **Delete Saved Tag Data (`eraseTag`)**
   - Available in both `debug` and `release` builds via **Delete Tag Data** (`ScannerMode.DELETE`, `ReaderRoute.Delete`).
   - First tap inspects the tag and returns `NfcEraseResult.ConfirmRequired` (showing the tag's character name and highscore, or warning about non-game NDEF data) or `AlreadyBlank` if already empty.
   - After user confirmation, tapping the same tag writes an empty NDEF message (`TNF_EMPTY`), wiping the character and highscore so the tag returns cleanly to `BlankOrUnconfiguredTag`.

### 2.5 Activity Lifecycle & `ReaderRoute` State Machine (`MainActivity`)

`MainActivity` dynamically routes `NfcAdapter.ReaderCallback` via `ReaderRoute` and `syncReaderRouteAndMode()` using NFC flags `FLAG_READER_NFC_A | FLAG_READER_NFC_B | FLAG_READER_NFC_F | FLAG_READER_NFC_V`:

| App State | `ReaderRoute` | `NfcAdapter` Reader Mode | Behavior on Tag Tap |
| :--- | :--- | :--- | :--- |
| `ScanScreen` (`SCAN`) | `ReaderRoute.Scan` | Enabled | Reads tag (`NfcTagReader`), updates `ScanUiState` (`Success` / `BlankOrUnconfiguredTag` / `Error`). |
| `ScanScreen` (`CREATE`, valid name, no pending overwrite modal) | `ReaderRoute.Create` | Enabled | Writes/formats tag (`NfcTagWriter`), checks overwrite guard, returns to `SCAN` on success. |
| `ScanScreen` (`DELETE`, no pending confirmation modal) | `ReaderRoute.Delete` | Enabled | Inspects tag for confirmation, then writes `TNF_EMPTY` on confirmed tap to erase saved data. |
| `ScanScreen` (`CREATE` invalid/confirming, or `DELETE` confirming) | `ReaderRoute.Disabled` | Disabled | Prevents accidental writes or erases while awaiting user confirmation. |
| Active `GameScreen` run | `ReaderRoute.Disabled` | Disabled | Prevents accidental tag touches from interrupting combat. |
| `GameOverOverlay` with pending highscore target | `ReaderRoute.UpdateHighscore` | Enabled | Writes updated highscore if tag UID matches `expectedTagUidHex`. |
| `onPause()` | — | Disabled | Releases NFC reader mode when leaving foreground. |

**Configuration Changes & Intent Replay Prevention:**
- Launch NFC intents are processed in `onCreate` only when `savedInstanceState == null` and in `onNewIntent`, then cleared immediately via `setIntent(Intent())`.
- `onSaveInstanceState` / `restoreState` preserve `ScannerMode`, creator draft fields, `scannedCharacter`, `activeCharacter`, `pendingHighscoreSave`, and `highscoreSaveStatus` across screen rotations.

---

## 3. Game Design & Roguelike Architecture

### 3.1 Playable Archetypes (`CharacterArchetype`)

| Archetype | `tagKey` | Base HP | Speed | Base DMG | Attack Cooldown | Attack Range | Attack Kit | Sprite |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :--- | :--- |
| **Cyber Ranger** | `cyber_ranger` | 100 | 270 | 25 | 0.70 s | 215 | Fires 3 spread arrow projectiles (`±14°`) in walking direction. | `sprite_player.xml` |
| **Iron Vanguard** | `iron_vanguard` | 140 | 235 | 32 | 0.84 s | 108 | Close-range 180° half-circle swing in walking direction. | `sprite_player_vanguard.xml` |
| **Volt Striker** | `volt_striker` | 85 | 315 | 11 | 0.52 s | 135 | Auto-targets nearest enemy with a wide straight-line punch (`56` units wide). | `sprite_player_striker.xml` |

### 3.2 Enemies & Dynamic Difficulty Scaling (`HordeGameEngine`)

Enemies spawn along arena edges (`MAX_ACTIVE_ENEMIES = 40`), with spawn interval tightening from `1.20 s` down to `0.45 s` over `elapsedSec`:

| Enemy Type | Spawn Weight | Base HP | Base Speed | Contact DMG (Flat) | Base Score | XP Value | Special Behavior |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **Standard** | 54% | 45 | 130 | 15 | 25 | 10 | Direct pursuit (`sprite_enemy.xml`). |
| **Brute** | 23% | 125 | 75 | 24 | 50 | 25 | Large radius (`28f`), high HP tank (`sprite_enemy_brute.xml`). |
| **Dasher** | 23% | 35 | 175 | 18 | 40 | 16 | Enters `TELEGRAPHING` (`0.45 s`) at range `265f` (> Ranger range `215f`), then `DASHING` (`560` speed for `0.46 s` = `257.6` distance) (`sprite_enemy_dasher.xml`). |

**Time-Based Scaling (`createEnemy`):**
- **Enemy HP Scaling:** `hpScale = 1f + (t / 40f) * 0.55f + (t / 90f)^1.4 * 0.25f` applied equally to `hp` and `maxHp` (e.g., ~`1.63x` at 40 s, ~`2.49x` at 90 s).
- **Enemy Speed Bonus:** Up to `+45f` (`+100%` weight for Standard, `45%` for Brute, `80%` for Dasher).
- **Score Scaling:** `scoreScale = 1f + (t / 60f) * 0.35f` rewards surviving into tougher waves.
- **Flat Contact Damage:** `contactDamage` does **not** scale over time so Chestplate damage reduction stays predictable and meaningful.

### 3.3 Run-Only Armor-Piece Leveling

All leveling happens purely inside `HordeGameState` and resets to `0` on **Play Again** or returning to the scanner:
- **XP Curve:** `xpRequiredForLevel(L) = 30 + (L - 1) * 20 + (L - 1)^2 * 3` (Level 1 -> 2 takes `30 XP`, i.e. 3 Standard kills).
- **Level-Up Pause:** When `xp >= xpToNextLevel`, `level` increments, excess XP carries over, `pendingLevelUp` becomes `true`, and both `HordeGameEngine.step` and `GameScreen`'s frame loop pause while `LevelUpOverlay` displays 3 armor choices:

| Armor Slot (`RunArmorSlot`) | Icon (`res/drawable/`) | In-Round Effect |
| :--- | :--- | :--- |
| **Helmet** (`HELMET`) | `ic_gear_helm.xml` | **More DPS:** `+maxOf(3, round(attackDamage * 0.18))` damage and `attackCooldownSec * 0.90f` (floored at `0.20 s`). |
| **Chestplate** (`CHESTPLATE`) | `ic_gear_brust.xml` | **Flat Damage Reduction:** `+3` flat `damageReduction` per rank; contact damage is `(contactDamage - damageReduction).coerceAtLeast(1)`. |
| **Legware** (`LEGWARE`) | `ic_gear_beine.xml` | **Movement Speed:** `+maxOf(22f, baseSpeed * 0.10f)` move speed per rank (capped at `480f`). |

### 3.4 Responsive 2D Arena & Touch Controls (`HordeArenaCanvas`)
- **World Scaling:** Maps the shorter screen side to `600f` logical units (`LOGICAL_ARENA_SHORT_SIDE`), scaling sprites, attack radii, projectiles, and movement consistently across phones and tablets.
- **Controls:** Dragging anywhere in the arena spawns a dynamic density-scaled virtual joystick (`46.dp` max radius, `12.dp` knob); attacks trigger automatically on cooldown.

---

## 4. Security & Integrity Considerations

| Area | Implemented Mitigation | Notes |
| :--- | :--- | :--- |
| **Backup Exposure** | `android:allowBackup="false"` in `AndroidManifest.xml`; no `SharedPreferences` character DB exists anymore. | Eliminates local save tampering and backup-based character cloning. |
| **Malformed / Oversized NFC Data** | `NfcTagReader` enforces `MAX_NDEF_PAYLOAD_BYTES = 1024`, `MAX_NDEF_RECORDS = 16`, `MAX_NDEF_MESSAGES = 8`, `MAX_TAG_UID_BYTES = 32`. `NfcTagCodec` enforces `MAX_PAYLOAD_BYTES = 144`, `MAX_NAME_LENGTH = 24`, strict `v1` header, known `archetypeKey`, and `highscore >= 0`. | Rejects oversized/corrupted payloads and control characters without crashing. |
| **Accidental Tag Overwrites** | Creator checks for existing valid characters when `allowOverwrite == false` (`TagAlreadyHasCharacter`); Highscore save checks `expectedTagUidHex` (`WrongTag`). | Plain NDEF text tags are intentionally user-writable for open-source accessibility; cryptographic tag signing is out of scope. |
| **Intent Replay on Rotation** | Launch intents are read only when `savedInstanceState == null` (or in `onNewIntent`) and cleared via `setIntent(Intent())`. | Prevents re-applying stale NFC intents after configuration changes. |

---

## 5. Verification Summary

- **Unit Tests (`app:testDebugUnitTest`):** **24 passed, 0 skipped, 0 failed** across `NfcTagReaderTest`, `HordeGameEngineTest`, and `ExampleUnitTest`:
  - `NfcTagCodec` encode/decode round-trip, NTAG213 `< 144`-byte payload limit, strict rejection of invalid/blank payloads, name sanitization, RTD UTF-8/UTF-16 parsing, tag UID formatting, and delete-state/blank-message checks.
  - `HordeGameEngine` archetype stats, movement/clamping, all 3 attack kits, Dasher telegraph/dash range, edge spawning, enemy HP scaling with flat contact damage, XP/level-up pausing, Helmet/Chestplate/Legware stat math (including `>= 1` contact damage floor), and full run reset.
- **APK Builds (`app:assembleDebug`, `app:assembleRelease`):**
  - `app/build/outputs/apk/debug/NFC-Hordeshooter-0.3.1-alpha-debug.apk` (full NFC features + no-NFC test character picker)
  - `app/build/outputs/apk/release/NFC-Hordeshooter-0.3.1-alpha-release.apk` (NFC tag required; Create Tag & Delete Tag Data included)
