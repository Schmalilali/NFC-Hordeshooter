package com.example.nfc_hordeshooter.data

/**
 * Die drei spielbaren Charakter-Archetypen des Roguelike-Spiels.
 */
enum class CharacterArchetype(
    val tagKey: String,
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
        tagKey = "cyber_ranger",
        displayName = "Cyber Ranger",
        roleLabel = "3 Pfeile · Große Reichweite",
        baseHp = 100,
        baseSpeed = 270f,
        baseDamage = 25,
        baseAttackCooldownSec = 0.70f,
        attackRadius = 215f,
        accentColorArgb = 0xFF4DD0E1L
    ),
    IRON_VANGUARD(
        tagKey = "iron_vanguard",
        displayName = "Iron Vanguard",
        roleLabel = "Halbkreis-Hieb · Tank",
        baseHp = 140,
        baseSpeed = 235f,
        baseDamage = 32,
        baseAttackCooldownSec = 0.84f,
        attackRadius = 108f,
        accentColorArgb = 0xFFFFB74DL
    ),
    VOLT_STRIKER(
        tagKey = "volt_striker",
        displayName = "Volt Striker",
        roleLabel = "Auto-Ziel Stoß · Schnell",
        baseHp = 85,
        baseSpeed = 315f,
        baseDamage = 11,
        baseAttackCooldownSec = 0.52f,
        attackRadius = 135f,
        accentColorArgb = 0xFFCE93D8L
    );

    companion object {
        /**
         * Strikter Lookup anhand bekannter Archetyp-Schlüssel (z. B. `cyber_ranger`).
         * Gibt `null` zurück, wenn der Wert keinem bekannten Charakter entspricht.
         */
        fun fromTagKey(value: String): CharacterArchetype? {
            val normalized = value.trim().lowercase()
            return entries.firstOrNull { it.tagKey == normalized }
        }
    }
}
