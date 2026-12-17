# NFC-Hordeshooter

An Android Jetpack Compose 2D roguelike horde-shooter where your playable character and their highscore live directly on an NFC tag.

## Features

- **NFC-Backed Characters (No Local Profile Database):** Characters are read directly from and written directly to NFC tags (`Ndef` / `NdefFormatable`).
- **In-App Character Creator:** Provision blank or rewritable NFC tags directly inside the app with an overwrite confirmation guard if a tag already holds a character.
- **3 Playable Archetypes:**
  - **Cyber Ranger (`cyber_ranger`):** Fires 3 arrow projectiles in your walking direction (`100 HP`, `270 Speed`, `25 DMG`, `215 Range`).
  - **Iron Vanguard (`iron_vanguard`):** Close-range 180° half-circle swing in your walking direction (`140 HP`, `235 Speed`, `32 DMG`, `108 Range`).
  - **Volt Striker (`volt_striker`):** Auto-targets the nearest enemy in range with a broad straight-line punch (`85 HP`, `315 Speed`, `11 DMG`, `135 Range`).
- **3 Enemy Types:** Standard chasers, heavy high-HP **Brutes**, and fast **Dashers** with a telegraphed long-range dash.
- **Tag-Backed Highscore Updates:** When you beat your tag's highscore at Game Over, hold the matching NFC tag to the device to persist the new highscore on the tag itself.

## Supported NFC Tags & NDEF Payload Format

- **Supported Tag Types:** Rewritable NDEF and factory-blank `NdefFormatable` NFC tags such as **NTAG213** (144 bytes user memory), **NTAG215**, and **NTAG216**. Read-only locked tags cannot be created or updated.
- **NDEF Record Type:** Standard NFC Forum Text Record (`RTD_TEXT`, UTF-8, language `"en"`).
- **Compact Payload Format:**
  ```text
  v1|<archetypeKey>|<name>|<highscore>
  ```
  Example:
  ```text
  v1|cyber_ranger|Blaze|1280
  ```
  - `version`: Must be `v1`.
  - `archetypeKey`: One of `cyber_ranger`, `iron_vanguard`, `volt_striker`.
  - `name`: Player-chosen name (max 24 characters; `|` and ISO control characters are stripped).
  - `highscore`: Non-negative integer (`>= 0`).

## How to Create a Character Tag In-App

1. Open **NFC Hordeshooter** with NFC enabled on your Android device.
2. Tap **Create Tag** (or tap a blank/unconfigured NFC tag and press **Blank tag detected — Create character on this tag**).
3. Select one of the 3 archetypes (`Cyber Ranger`, `Iron Vanguard`, or `Volt Striker`).
4. Enter a character name.
5. Hold a blank or rewritable NFC tag to the back of your device. If the tag already holds a character, confirm or cancel before overwriting.
6. Once written, tap **Start Game**.
