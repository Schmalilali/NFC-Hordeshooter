package com.example.nfc_hordeshooter

import android.content.SharedPreferences
import com.example.nfc_hordeshooter.data.EquipmentSlot
import com.example.nfc_hordeshooter.data.LocalCharacterRepository
import com.example.nfc_hordeshooter.data.UpgradeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCharacterRepositoryTest {

    @Test
    fun loadProfile_returnsNullForUnknownCharacter() {
        val repository = LocalCharacterRepository(InMemorySharedPreferences())

        val result = repository.loadProfile("unknown_hero")

        assertNull(result)
    }

    @Test
    fun getOrCreateOnFirstScan_initializesDefaultStatsAndPersists() {
        val prefs = InMemorySharedPreferences()
        val repository = LocalCharacterRepository(prefs)

        val created = repository.getOrCreateOnFirstScan("cyber_ranger_01")

        assertEquals("cyber_ranger_01", created.characterId)
        assertEquals("Cyber Ranger 01", created.displayName)
        assertEquals(1, created.level)
        assertEquals(0, created.highscore)
        assertEquals(0, created.coins)
        assertEquals(0, created.helmLevel)
        assertEquals(0, created.brustLevel)
        assertEquals(0, created.beineLevel)

        // Auch eine neue Repository-Instanz auf demselben Speicher liest dasselbe Profil.
        val reloaded = LocalCharacterRepository(prefs).loadProfile("cyber_ranger_01")
        assertEquals(created, reloaded)
    }

    @Test
    fun updateAfterRun_updatesHighscoreCoinsAndLevelWithoutLoweringHighscore() {
        val repository = LocalCharacterRepository(InMemorySharedPreferences())
        repository.getOrCreateOnFirstScan("knight_01")

        val afterFirstRun = repository.updateAfterRun(
            characterId = "knight_01",
            runScore = 500,
            earnedCoins = 25,
            reachedLevel = 2
        )
        assertEquals(500, afterFirstRun.highscore)
        assertEquals(25, afterFirstRun.coins)
        assertEquals(2, afterFirstRun.level)

        val afterLowerRun = repository.updateAfterRun(
            characterId = "knight_01",
            runScore = 300,
            earnedCoins = 15,
            reachedLevel = 1
        )
        assertEquals(500, afterLowerRun.highscore)
        assertEquals(40, afterLowerRun.coins)
        assertEquals(2, afterLowerRun.level)
    }

    @Test
    fun upgradeEquipment_upgradesHelmBrustAndBeineAndChecksCoins() {
        val repository = LocalCharacterRepository(InMemorySharedPreferences())
        repository.getOrCreateOnFirstScan("mage_01")
        repository.updateAfterRun("mage_01", runScore = 200, earnedCoins = 35)

        val helmUpgrade = repository.upgradeEquipment("mage_01", EquipmentSlot.HELM)
        assertTrue(helmUpgrade is UpgradeResult.Success)
        val afterHelm = (helmUpgrade as UpgradeResult.Success).profile
        assertEquals(1, afterHelm.helmLevel)
        assertEquals(0, afterHelm.brustLevel)
        assertEquals(0, afterHelm.beineLevel)
        assertEquals(25, afterHelm.coins)

        val brustUpgrade = repository.upgradeEquipment("mage_01", EquipmentSlot.BRUST)
        assertTrue(brustUpgrade is UpgradeResult.Success)
        val afterBrust = (brustUpgrade as UpgradeResult.Success).profile
        assertEquals(1, afterBrust.brustLevel)
        assertEquals(15, afterBrust.coins)

        val beineUpgrade = repository.upgradeEquipment("mage_01", EquipmentSlot.BEINE)
        assertTrue(beineUpgrade is UpgradeResult.Success)
        val afterBeine = (beineUpgrade as UpgradeResult.Success).profile
        assertEquals(1, afterBeine.beineLevel)
        assertEquals(5, afterBeine.coins)

        // Zweites Helm-Upgrade kostet 20 Coins, vorhanden sind nur 5.
        val insufficient = repository.upgradeEquipment("mage_01", EquipmentSlot.HELM)
        assertTrue(insufficient is UpgradeResult.InsufficientCoins)
        val error = insufficient as UpgradeResult.InsufficientCoins
        assertEquals(20, error.required)
        assertEquals(5, error.available)

        val persisted = repository.loadProfile("mage_01")
        assertNotNull(persisted)
        assertEquals(1, persisted?.helmLevel)
        assertEquals(5, persisted?.coins)
    }

    @Test
    fun applyLevelUpUpgrade_persistsReachedLevelAndChosenSlot() {
        val repository = LocalCharacterRepository(InMemorySharedPreferences())
        repository.getOrCreateOnFirstScan("paladin_01")

        val updated = repository.applyLevelUpUpgrade(
            characterId = "paladin_01",
            reachedLevel = 3,
            slot = EquipmentSlot.BRUST
        )

        assertEquals(3, updated.level)
        assertEquals(0, updated.helmLevel)
        assertEquals(1, updated.brustLevel)
        assertEquals(0, updated.beineLevel)

        val reloaded = repository.loadProfile("paladin_01")
        assertEquals(updated, reloaded)
    }

    @Test
    fun profilesWithSpecialCharactersInId_doNotCollide() {
        val repository = LocalCharacterRepository(InMemorySharedPreferences())

        repository.updateAfterRun("TAG-04:A1", runScore = 100, earnedCoins = 10)
        repository.updateAfterRun("TAG-04_A1", runScore = 900, earnedCoins = 90)

        assertEquals(100, repository.loadProfile("TAG-04:A1")?.highscore)
        assertEquals(900, repository.loadProfile("TAG-04_A1")?.highscore)
    }

    @Test
    fun updateAfterRun_preventsCoinIntegerOverflow() {
        val repository = LocalCharacterRepository(InMemorySharedPreferences())
        repository.getOrCreateOnFirstScan("iron_vanguard")
        repository.updateAfterRun("iron_vanguard", runScore = 100, earnedCoins = 999_999_990)

        val afterOverflowAttempt = repository.updateAfterRun(
            characterId = "iron_vanguard",
            runScore = 200,
            earnedCoins = 500
        )

        assertTrue(afterOverflowAttempt.coins > 0)
        assertEquals(1_000_000_000, afterOverflowAttempt.coins)
    }

    /**
     * Schlanke In-Memory-Implementierung von [SharedPreferences] für schnelle JVM-Unit-Tests.
     */
    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int =
            (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = Editor(data)

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        private class Editor(
            private val target: MutableMap<String, Any?>
        ) : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(
                key: String?,
                values: MutableSet<String>?
            ): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) target.clear()
                pending.forEach { (key, value) ->
                    if (value == null) target.remove(key) else target[key] = value
                }
            }
        }
    }
}
