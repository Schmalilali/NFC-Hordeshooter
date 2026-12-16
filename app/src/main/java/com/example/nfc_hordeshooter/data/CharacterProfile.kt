package com.example.nfc_hordeshooter.data

/**
 * Die drei festen Ausrüstungs-Slots jedes Charakters.
 */
enum class EquipmentSlot(val label: String) {
    HELM("Helm"),
    BRUST("Brust"),
    BEINE("Beine")
}

/**
 * Persistierbares Profil eines per NFC erkannten Spielcharakters.
 *
 * Startwerte bei Erst-Scan:
 * - [level] = 1
 * - [highscore] = 0
 * - [coins] = 0
 * - [helmLevel], [brustLevel], [beineLevel] = jeweils 0
 */
data class CharacterProfile(
    val characterId: String,
    val displayName: String,
    val archetype: CharacterArchetype = CharacterArchetype.fromCharacterId(characterId),
    val level: Int = INITIAL_LEVEL,
    val highscore: Int = INITIAL_HIGHSCORE,
    val coins: Int = INITIAL_COINS,
    val helmLevel: Int = INITIAL_EQUIPMENT_LEVEL,
    val brustLevel: Int = INITIAL_EQUIPMENT_LEVEL,
    val beineLevel: Int = INITIAL_EQUIPMENT_LEVEL
) {
    /**
     * Liefert die aktuelle Ausrüstungsstufe für den angegebenen [slot].
     */
    fun levelFor(slot: EquipmentSlot): Int = when (slot) {
        EquipmentSlot.HELM -> helmLevel
        EquipmentSlot.BRUST -> brustLevel
        EquipmentSlot.BEINE -> beineLevel
    }

    /**
     * Erzeugt eine Kopie mit um +1 erhöhter Stufe im angegebenen [slot].
     */
    fun withUpgradedSlot(slot: EquipmentSlot): CharacterProfile = when (slot) {
        EquipmentSlot.HELM -> copy(helmLevel = helmLevel + 1)
        EquipmentSlot.BRUST -> copy(brustLevel = brustLevel + 1)
        EquipmentSlot.BEINE -> copy(beineLevel = beineLevel + 1)
    }

    companion object {
        const val INITIAL_LEVEL = 1
        const val INITIAL_HIGHSCORE = 0
        const val INITIAL_COINS = 0
        const val INITIAL_EQUIPMENT_LEVEL = 0

        /**
         * Erzeugt aus einer technischen `characterId` (z. B. `cyber_ranger_01`)
         * einen lesbaren Standard-Anzeigenamen (`Cyber Ranger 01`).
         */
        fun defaultDisplayName(characterId: String): String {
            val cleaned = characterId.trim()
            if (cleaned.isEmpty()) return "Unbekannter Held"

            return cleaned
                .replace('_', ' ')
                .replace('-', ' ')
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { part ->
                    part.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                    }
                }
                .ifBlank { cleaned }
        }
    }
}
