package com.example.nfc_hordeshooter.data

/**
 * Die drei spielbaren Charakter-Archetypen des Demo-Spiels.
 * Jeder erkannte NFC-Tag wird über seine `characterId` eindeutig einem der drei Charaktere zugeordnet.
 */
enum class CharacterArchetype(
    val defaultId: String,
    val displayName: String,
    val roleLabel: String,
    val baseHp: Int,
    val baseSpeed: Float,
    val baseDamage: Int,
    val baseAttackCooldownSec: Float,
    val attackRadius: Float,
    val accentColorArgb: Long
) {
    CYBER_RANGER(
        defaultId = "cyber_ranger",
        displayName = "Cyber Ranger",
        roleLabel = "Ausgewogen · Große Reichweite",
        baseHp = 100,
        baseSpeed = 270f,
        baseDamage = 25,
        baseAttackCooldownSec = 0.70f,
        attackRadius = 148f,
        accentColorArgb = 0xFF4DD0E1L
    ),
    IRON_VANGUARD(
        defaultId = "iron_vanguard",
        displayName = "Iron Vanguard",
        roleLabel = "Tank · Hohe HP & Schaden",
        baseHp = 140,
        baseSpeed = 235f,
        baseDamage = 32,
        baseAttackCooldownSec = 0.84f,
        attackRadius = 128f,
        accentColorArgb = 0xFFFFB74DL
    ),
    VOLT_STRIKER(
        defaultId = "volt_striker",
        displayName = "Volt Striker",
        roleLabel = "Schnell · Hohes Angriffstempo",
        baseHp = 85,
        baseSpeed = 315f,
        baseDamage = 22,
        baseAttackCooldownSec = 0.52f,
        attackRadius = 135f,
        accentColorArgb = 0xFFCE93D8L
    );

    companion object {
        /**
         * Ordnet eine beliebige `characterId` (NDEF-Text oder Tag-UID) deterministisch einem
         * der drei möglichen Charaktere zu.
         */
        fun fromCharacterId(characterId: String): CharacterArchetype {
            val normalized = characterId.trim().lowercase()
            return when {
                normalized.contains("vanguard") ||
                    normalized.contains("knight") ||
                    normalized.contains("tank") ||
                    normalized == "2" -> IRON_VANGUARD

                normalized.contains("striker") ||
                    normalized.contains("volt") ||
                    normalized.contains("mage") ||
                    normalized == "3" -> VOLT_STRIKER

                normalized.contains("ranger") ||
                    normalized.contains("cyber") ||
                    normalized == "1" -> CYBER_RANGER

                else -> {
                    val index = (normalized.hashCode() and 0x7FFFFFFF) % entries.size
                    entries[index]
                }
            }
        }

        fun fromNameOrDefault(name: String?, fallbackCharacterId: String): CharacterArchetype {
            if (!name.isNullOrBlank()) {
                entries.firstOrNull { it.name == name }?.let { return it }
            }
            return fromCharacterId(fallbackCharacterId)
        }
    }
}
