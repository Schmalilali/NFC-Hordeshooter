package com.example.nfc_hordeshooter.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Ergebnis eines Ausrüstungs-Upgrades.
 */
sealed interface UpgradeResult {
    data class Success(val profile: CharacterProfile) : UpgradeResult
    data class InsufficientCoins(val required: Int, val available: Int) : UpgradeResult
    data object ProfileNotFound : UpgradeResult
}

/**
 * Lokale Persistenzschicht für [CharacterProfile]-Daten auf Basis von [SharedPreferences].
 *
 * Alle Daten eines Charakters werden unter einem eindeutig hex-kodierten Schlüssel-Präfix
 * abgelegt, sodass beliebige `characterId`-Zeichenketten kollisionsfrei gespeichert werden.
 */
class LocalCharacterRepository(
    private val preferences: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    /**
     * Lädt das gespeicherte Profil zu [characterId] oder gibt `null` zurück,
     * falls dieser Charakter noch nie gescannt wurde.
     */
    fun loadProfile(characterId: String): CharacterProfile? {
        val normalizedId = sanitizeId(characterId) ?: return null

        val prefix = keyPrefix(normalizedId)
        if (!preferences.getBoolean("${prefix}$SUFFIX_EXISTS", false)) {
            return null
        }

        val displayName = preferences.getString("${prefix}$SUFFIX_DISPLAY_NAME", null)
            ?.takeIf { it.isNotBlank() }
            ?: CharacterProfile.defaultDisplayName(normalizedId)
        val archetype = CharacterArchetype.fromNameOrDefault(
            name = preferences.getString("${prefix}$SUFFIX_ARCHETYPE", null),
            fallbackCharacterId = normalizedId
        )

        return CharacterProfile(
            characterId = normalizedId,
            displayName = displayName,
            archetype = archetype,
            level = preferences.getInt("${prefix}$SUFFIX_LEVEL", CharacterProfile.INITIAL_LEVEL)
                .coerceIn(CharacterProfile.INITIAL_LEVEL, MAX_STAT_VALUE),
            highscore = preferences.getInt("${prefix}$SUFFIX_HIGHSCORE", CharacterProfile.INITIAL_HIGHSCORE)
                .coerceIn(CharacterProfile.INITIAL_HIGHSCORE, MAX_STAT_VALUE),
            coins = preferences.getInt("${prefix}$SUFFIX_COINS", CharacterProfile.INITIAL_COINS)
                .coerceIn(CharacterProfile.INITIAL_COINS, MAX_STAT_VALUE),
            helmLevel = preferences.getInt("${prefix}$SUFFIX_HELM_LEVEL", CharacterProfile.INITIAL_EQUIPMENT_LEVEL)
                .coerceIn(CharacterProfile.INITIAL_EQUIPMENT_LEVEL, MAX_EQUIPMENT_LEVEL),
            brustLevel = preferences.getInt("${prefix}$SUFFIX_BRUST_LEVEL", CharacterProfile.INITIAL_EQUIPMENT_LEVEL)
                .coerceIn(CharacterProfile.INITIAL_EQUIPMENT_LEVEL, MAX_EQUIPMENT_LEVEL),
            beineLevel = preferences.getInt("${prefix}$SUFFIX_BEINE_LEVEL", CharacterProfile.INITIAL_EQUIPMENT_LEVEL)
                .coerceIn(CharacterProfile.INITIAL_EQUIPMENT_LEVEL, MAX_EQUIPMENT_LEVEL)
        )
    }

    /**
     * Lädt ein bestehendes Profil oder legt beim Erst-Scan eines NFC-Tags ein neues
     * [CharacterProfile] mit Standard-Startwerten an und speichert es lokal.
     */
    fun getOrCreateOnFirstScan(
        characterId: String,
        displayName: String = CharacterProfile.defaultDisplayName(characterId)
    ): CharacterProfile {
        val normalizedId = requireNotNull(sanitizeId(characterId)) {
            "characterId darf nicht leer sein."
        }

        loadProfile(normalizedId)?.let { existing ->
            return existing
        }

        val initialProfile = CharacterProfile(
            characterId = normalizedId,
            displayName = displayName.trim().take(MAX_DISPLAY_NAME_LENGTH)
                .ifEmpty { CharacterProfile.defaultDisplayName(normalizedId) },
            archetype = CharacterArchetype.fromCharacterId(normalizedId)
        )
        return saveProfile(initialProfile)
    }

    /**
     * Speichert den kompletten Zustand eines [CharacterProfile] lokal ab.
     */
    fun saveProfile(profile: CharacterProfile): CharacterProfile {
        val normalizedId = requireNotNull(sanitizeId(profile.characterId)) {
            "characterId darf nicht leer sein."
        }

        val sanitized = profile.copy(
            characterId = normalizedId,
            displayName = profile.displayName.trim().take(MAX_DISPLAY_NAME_LENGTH)
                .ifEmpty { CharacterProfile.defaultDisplayName(normalizedId) },
            level = profile.level.coerceIn(CharacterProfile.INITIAL_LEVEL, MAX_STAT_VALUE),
            highscore = profile.highscore.coerceIn(CharacterProfile.INITIAL_HIGHSCORE, MAX_STAT_VALUE),
            coins = profile.coins.coerceIn(CharacterProfile.INITIAL_COINS, MAX_STAT_VALUE),
            helmLevel = profile.helmLevel.coerceIn(CharacterProfile.INITIAL_EQUIPMENT_LEVEL, MAX_EQUIPMENT_LEVEL),
            brustLevel = profile.brustLevel.coerceIn(CharacterProfile.INITIAL_EQUIPMENT_LEVEL, MAX_EQUIPMENT_LEVEL),
            beineLevel = profile.beineLevel.coerceIn(CharacterProfile.INITIAL_EQUIPMENT_LEVEL, MAX_EQUIPMENT_LEVEL)
        )

        val prefix = keyPrefix(normalizedId)
        preferences.edit {
            putBoolean("${prefix}$SUFFIX_EXISTS", true)
            putString("${prefix}$SUFFIX_DISPLAY_NAME", sanitized.displayName)
            putString("${prefix}$SUFFIX_ARCHETYPE", sanitized.archetype.name)
            putInt("${prefix}$SUFFIX_LEVEL", sanitized.level)
            putInt("${prefix}$SUFFIX_HIGHSCORE", sanitized.highscore)
            putInt("${prefix}$SUFFIX_COINS", sanitized.coins)
            putInt("${prefix}$SUFFIX_HELM_LEVEL", sanitized.helmLevel)
            putInt("${prefix}$SUFFIX_BRUST_LEVEL", sanitized.brustLevel)
            putInt("${prefix}$SUFFIX_BEINE_LEVEL", sanitized.beineLevel)
        }

        return sanitized
    }

    /**
     * Aktualisiert das Profil nach einem gespielten Run:
     * - Übernimmt [runScore], falls ein neuer [CharacterProfile.highscore] erreicht wurde
     * - Addiert verdiente [earnedCoins] (überlaufgeschützt)
     * - Sichert optional ein im Run erreichtes [reachedLevel]
     */
    fun updateAfterRun(
        characterId: String,
        runScore: Int,
        earnedCoins: Int,
        reachedLevel: Int? = null
    ): CharacterProfile {
        val current = getOrCreateOnFirstScan(characterId)
        val safeCoins = (current.coins.toLong() + earnedCoins.coerceAtLeast(0).toLong())
            .coerceAtMost(MAX_STAT_VALUE.toLong())
            .toInt()
        val updated = current.copy(
            level = maxOf(current.level, reachedLevel ?: current.level),
            highscore = maxOf(current.highscore, runScore.coerceAtLeast(0)),
            coins = safeCoins
        )
        return saveProfile(updated)
    }

    /**
     * Speichert ein im Run erreichtes [reachedLevel] zusammen mit der gewählten
     * Level-Up-Ausrüstung ([slot]: Helm, Brust oder Beine) lokal ab.
     */
    fun applyLevelUpUpgrade(
        characterId: String,
        reachedLevel: Int,
        slot: EquipmentSlot
    ): CharacterProfile {
        val current = getOrCreateOnFirstScan(characterId)
        val updated = current
            .withUpgradedSlot(slot)
            .copy(level = maxOf(current.level, reachedLevel.coerceAtLeast(CharacterProfile.INITIAL_LEVEL)))
        return saveProfile(updated)
    }

    /**
     * Erhöht die Stufe des angegebenen [slot] (`HELM`, `BRUST`, `BEINE`) um +1,
     * sofern genügend Coins vorhanden sind.
     *
     * Ist [cost] `null`, wird der Standardpreis über [calculateUpgradeCost] berechnet.
     */
    fun upgradeEquipment(
        characterId: String,
        slot: EquipmentSlot,
        cost: Int? = null
    ): UpgradeResult {
        val current = loadProfile(characterId) ?: return UpgradeResult.ProfileNotFound
        val actualCost = (cost ?: calculateUpgradeCost(current.levelFor(slot))).coerceAtLeast(0)

        if (current.coins < actualCost) {
            return UpgradeResult.InsufficientCoins(
                required = actualCost,
                available = current.coins
            )
        }

        val upgraded = current
            .withUpgradedSlot(slot)
            .copy(coins = current.coins - actualCost)

        return UpgradeResult.Success(saveProfile(upgraded))
    }

    /**
     * Berechnet die Upgrade-Kosten für die nächste Stufe ausgehend von [currentSlotLevel].
     */
    fun calculateUpgradeCost(currentSlotLevel: Int): Int {
        return BASE_UPGRADE_COST * (currentSlotLevel.coerceAtLeast(0) + 1)
    }

    private fun sanitizeId(rawId: String): String? {
        val cleaned = rawId.trim().take(MAX_CHARACTER_ID_LENGTH)
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private fun keyPrefix(characterId: String): String {
        val hexId = characterId
            .toByteArray(Charsets.UTF_8)
            .joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xFF) }
        return "char_${hexId}_"
    }

    companion object {
        private const val PREFS_NAME = "nfc_hordeshooter_characters"
        private const val BASE_UPGRADE_COST = 10
        private const val MAX_CHARACTER_ID_LENGTH = 64
        private const val MAX_DISPLAY_NAME_LENGTH = 48
        private const val MAX_STAT_VALUE = 1_000_000_000
        private const val MAX_EQUIPMENT_LEVEL = 999

        private const val SUFFIX_EXISTS = "exists"
        private const val SUFFIX_DISPLAY_NAME = "display_name"
        private const val SUFFIX_ARCHETYPE = "archetype"
        private const val SUFFIX_LEVEL = "level"
        private const val SUFFIX_HIGHSCORE = "highscore"
        private const val SUFFIX_COINS = "coins"
        private const val SUFFIX_HELM_LEVEL = "helm_level"
        private const val SUFFIX_BRUST_LEVEL = "brust_level"
        private const val SUFFIX_BEINE_LEVEL = "beine_level"
    }
}
