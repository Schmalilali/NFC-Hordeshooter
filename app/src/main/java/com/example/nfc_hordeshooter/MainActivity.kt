package com.example.nfc_hordeshooter

import android.content.ActivityNotFoundException
import android.content.Intent
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.nfc_hordeshooter.data.CharacterProfile
import com.example.nfc_hordeshooter.data.EquipmentSlot
import com.example.nfc_hordeshooter.data.LocalCharacterRepository
import com.example.nfc_hordeshooter.data.UpgradeResult
import com.example.nfc_hordeshooter.nfc.CharacterIdSource
import com.example.nfc_hordeshooter.nfc.NfcReadResult
import com.example.nfc_hordeshooter.nfc.NfcTagReader
import com.example.nfc_hordeshooter.ui.screens.GameScreen
import com.example.nfc_hordeshooter.ui.screens.ScanScreen
import com.example.nfc_hordeshooter.ui.state.NfcScanStatus
import com.example.nfc_hordeshooter.ui.state.ScanUiState
import com.example.nfc_hordeshooter.ui.theme.NfcHordeshooterTheme

/**
 * Einstiegs-Activity für das NFC-Demo-Spiel.
 *
 * Verantwortlich für:
 * - Stabilen Lebenszyklus des [NfcAdapter] (Reader-Mode auf dem Scanner, Deaktivierung im Spiel/Hintergrund)
 * - Einmalige Verarbeitung eingehender NFC-Intents ohne Replay nach Konfigurationsänderungen
 * - Laden/Anlegen und Aktualisieren von [CharacterProfile]-Daten über [LocalCharacterRepository]
 * - Sicheres Umschalten zwischen [ScanScreen] und [GameScreen] inkl. System-Zurück-Navigation
 */
class MainActivity : ComponentActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private val nfcTagReader = NfcTagReader()
    private val characterRepository by lazy { LocalCharacterRepository(applicationContext) }

    private var scanUiState by mutableStateOf(ScanUiState())
    private var activeProfile by mutableStateOf<CharacterProfile?>(null)
    private var gameFeedbackMessage by mutableStateOf<String?>(null)

    /**
     * Wird im NFC-Reader-Modus auf einem Hintergrund-Thread aufgerufen,
     * sobald ein NFC-Tag erkannt wird.
     */
    private val readerCallback = NfcAdapter.ReaderCallback { tag ->
        val result = nfcTagReader.readTag(tag)
        runOnUiThread {
            if (!isFinishing && !isDestroyed && activeProfile == null) {
                applyReadResult(result)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        restoreState(savedInstanceState)

        // Nur beim initialen Start auswerten, damit beim Drehen kein alter Launch-Intent erneut greift.
        if (savedInstanceState == null) {
            handleNfcIntent(intent)
        }

        setContent {
            NfcHordeshooterTheme {
                val currentGameProfile = activeProfile
                BackHandler(enabled = currentGameProfile != null) {
                    returnToScanner()
                }

                if (currentGameProfile == null) {
                    ScanScreen(
                        uiState = scanUiState,
                        onStartGame = { characterId ->
                            startGameWithCharacter(characterId)
                        },
                        onOpenNfcSettings = ::openNfcSettings,
                        onSelectDemoCharacter = { demoCharacterId ->
                            val isFirstScan = characterRepository.loadProfile(demoCharacterId) == null
                            val profile = characterRepository.getOrCreateOnFirstScan(demoCharacterId)
                            scanUiState = scanUiState.copy(
                                characterId = demoCharacterId,
                                idSource = null,
                                characterProfile = profile,
                                isNewCharacter = isFirstScan
                            )
                        }
                    )
                } else {
                    GameScreen(
                        profile = currentGameProfile,
                        upgradeCostProvider = { slot ->
                            characterRepository.calculateUpgradeCost(currentGameProfile.levelFor(slot))
                        },
                        onSelectLevelUpUpgrade = { reachedLevel, slot ->
                            val updated = characterRepository.applyLevelUpUpgrade(
                                characterId = currentGameProfile.characterId,
                                reachedLevel = reachedLevel,
                                slot = slot
                            )
                            activeProfile = updated
                            scanUiState = scanUiState.copy(characterProfile = updated)
                            updated
                        },
                        onRunEnded = { score, earnedCoins, reachedLevel ->
                            val updated = characterRepository.updateAfterRun(
                                characterId = currentGameProfile.characterId,
                                runScore = score,
                                earnedCoins = earnedCoins,
                                reachedLevel = reachedLevel
                            )
                            activeProfile = updated
                            scanUiState = scanUiState.copy(characterProfile = updated)
                            gameFeedbackMessage = "Run gespeichert · Highscore: ${updated.highscore}"
                        },
                        onUpgradeEquipment = { slot ->
                            handleUpgrade(currentGameProfile.characterId, slot)
                        },
                        onBackToScanner = ::returnToScanner,
                        feedbackMessage = gameFeedbackMessage
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshNfcAvailability()
        if (activeProfile == null) {
            enableNfcReaderMode()
        }
    }

    override fun onPause() {
        super.onPause()
        disableNfcReaderMode()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNfcIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_CHARACTER_ID, scanUiState.characterId)
        outState.putString(KEY_ID_SOURCE, scanUiState.idSource?.name)
        outState.putBoolean(KEY_IS_NEW_CHARACTER, scanUiState.isNewCharacter)
        outState.putString(KEY_ACTIVE_CHARACTER_ID, activeProfile?.characterId)
    }

    private fun startGameWithCharacter(characterId: String) {
        val loaded = characterRepository.getOrCreateOnFirstScan(characterId)
        activeProfile = loaded
        gameFeedbackMessage = null
        // Während des Spiels Reader-Mode pausieren, damit zufälliger Tag-Kontakt den Run nicht stört.
        disableNfcReaderMode()
    }

    private fun returnToScanner() {
        activeProfile = null
        gameFeedbackMessage = null
        val refreshed = scanUiState.characterId?.let(characterRepository::loadProfile)
        scanUiState = scanUiState.copy(
            characterProfile = refreshed,
            isNewCharacter = false
        )
        refreshNfcAvailability()
        enableNfcReaderMode()
    }

    private fun restoreState(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) return

        val savedCharacterId = savedInstanceState.getString(KEY_CHARACTER_ID)
        val savedSource = savedInstanceState.getString(KEY_ID_SOURCE)
            ?.let { name -> CharacterIdSource.entries.firstOrNull { it.name == name } }
        val savedIsNew = savedInstanceState.getBoolean(KEY_IS_NEW_CHARACTER, false)
        val savedActiveCharacterId = savedInstanceState.getString(KEY_ACTIVE_CHARACTER_ID)

        if (!savedCharacterId.isNullOrBlank()) {
            val loadedProfile = characterRepository.loadProfile(savedCharacterId)
            scanUiState = ScanUiState(
                scanStatus = if (loadedProfile != null) {
                    NfcScanStatus.TAG_SCANNED
                } else {
                    NfcScanStatus.WAITING_FOR_TAG
                },
                characterId = savedCharacterId,
                idSource = savedSource,
                characterProfile = loadedProfile,
                isNewCharacter = savedIsNew
            )
        }

        if (!savedActiveCharacterId.isNullOrBlank()) {
            activeProfile = characterRepository.loadProfile(savedActiveCharacterId)
        }
    }

    private fun refreshNfcAvailability() {
        val adapter = nfcAdapter
        scanUiState = when {
            adapter == null -> scanUiState.copy(
                scanStatus = NfcScanStatus.NFC_UNSUPPORTED,
                statusDetail = null
            )

            !adapter.isEnabled -> scanUiState.copy(
                scanStatus = NfcScanStatus.NFC_DISABLED,
                statusDetail = null
            )

            scanUiState.canStartGame -> scanUiState.copy(
                scanStatus = NfcScanStatus.TAG_SCANNED,
                statusDetail = null
            )

            else -> scanUiState.copy(
                scanStatus = NfcScanStatus.WAITING_FOR_TAG,
                statusDetail = null
            )
        }
    }

    private fun enableNfcReaderMode() {
        val adapter = nfcAdapter ?: return
        if (!adapter.isEnabled || isFinishing || isDestroyed) return

        try {
            adapter.enableReaderMode(
                this,
                readerCallback,
                READER_MODE_FLAGS,
                null
            )
        } catch (_: IllegalStateException) {
            // Activity befindet sich nicht mehr im fortgesetzten Zustand.
        }
    }

    private fun disableNfcReaderMode() {
        try {
            nfcAdapter?.disableReaderMode(this)
        } catch (_: IllegalStateException) {
            // Ignorieren, falls die Activity bereits beendet wird.
        }
    }

    private fun handleNfcIntent(intent: Intent?) {
        val result = nfcTagReader.readIntent(intent) ?: return
        if (activeProfile != null) {
            activeProfile = null
            gameFeedbackMessage = null
        }
        applyReadResult(result)
        // Verarbeiteten NFC-Intent neutralisieren, um ein erneutes Auslösen zu verhindern.
        setIntent(Intent())
        enableNfcReaderMode()
    }

    private fun applyReadResult(result: NfcReadResult) {
        when (result) {
            is NfcReadResult.Success -> {
                val isFirstScan = characterRepository.loadProfile(result.characterId) == null
                val profile = characterRepository.getOrCreateOnFirstScan(result.characterId)
                scanUiState = ScanUiState(
                    scanStatus = NfcScanStatus.TAG_SCANNED,
                    characterId = result.characterId,
                    idSource = result.source,
                    characterProfile = profile,
                    isNewCharacter = isFirstScan
                )
            }

            is NfcReadResult.Error -> {
                scanUiState = scanUiState.copy(
                    scanStatus = NfcScanStatus.SCAN_ERROR,
                    statusDetail = result.message
                )
            }
        }
    }

    private fun handleUpgrade(characterId: String, slot: EquipmentSlot): CharacterProfile? {
        return when (val result = characterRepository.upgradeEquipment(characterId, slot)) {
            is UpgradeResult.Success -> {
                activeProfile = result.profile
                scanUiState = scanUiState.copy(characterProfile = result.profile)
                gameFeedbackMessage = "${slot.label} auf Stufe ${result.profile.levelFor(slot)} verbessert."
                result.profile
            }

            is UpgradeResult.InsufficientCoins -> {
                gameFeedbackMessage =
                    "Nicht genug Coins (${result.available}/${result.required} benötigt)."
                null
            }

            UpgradeResult.ProfileNotFound -> {
                gameFeedbackMessage = "Charakterprofil nicht gefunden."
                null
            }
        }
    }

    private fun openNfcSettings() {
        val nfcSettingsIntent = Intent(Settings.ACTION_NFC_SETTINGS)
        try {
            startActivity(nfcSettingsIntent)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    companion object {
        private const val READER_MODE_FLAGS =
            NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V

        private const val KEY_CHARACTER_ID = "key_character_id"
        private const val KEY_ID_SOURCE = "key_id_source"
        private const val KEY_IS_NEW_CHARACTER = "key_is_new_character"
        private const val KEY_ACTIVE_CHARACTER_ID = "key_active_character_id"
    }
}
