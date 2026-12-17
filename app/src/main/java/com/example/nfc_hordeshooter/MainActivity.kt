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
import com.example.nfc_hordeshooter.data.CharacterArchetype
import com.example.nfc_hordeshooter.data.TagCharacter
import com.example.nfc_hordeshooter.nfc.NfcEraseResult
import com.example.nfc_hordeshooter.nfc.NfcReadResult
import com.example.nfc_hordeshooter.nfc.NfcTagReader
import com.example.nfc_hordeshooter.nfc.NfcTagWriter
import com.example.nfc_hordeshooter.nfc.NfcWriteResult
import com.example.nfc_hordeshooter.ui.screens.GameScreen
import com.example.nfc_hordeshooter.ui.screens.HighscoreSaveState
import com.example.nfc_hordeshooter.ui.screens.ScanScreen
import com.example.nfc_hordeshooter.ui.state.CharacterCreatorState
import com.example.nfc_hordeshooter.ui.state.NfcScanStatus
import com.example.nfc_hordeshooter.ui.state.ScanUiState
import com.example.nfc_hordeshooter.ui.state.ScannerMode
import com.example.nfc_hordeshooter.ui.state.TagDeleteState
import com.example.nfc_hordeshooter.ui.theme.NfcHordeshooterTheme

/**
 * Einstiegs-Activity für den tag-gestützten NFC-Hordeshooter.
 *
 * Routet den `NfcAdapter.ReaderCallback` abhängig vom Zustand:
 * - Scanner (`SCAN`): Liest Tags über [NfcTagReader]
 * - Character Creator (`CREATE`): Beschreibt leere/überschreibbare Tags über [NfcTagWriter]
 * - Aktiver Run: Reader-Mode pausiert
 * - Game Over mit neuem Highscore: Reader-Mode aktiv zum Speichern auf dem passenden Tag
 */
class MainActivity : ComponentActivity() {

    private sealed interface ReaderRoute {
        data object Scan : ReaderRoute
        data class Create(val character: TagCharacter, val allowOverwrite: Boolean) : ReaderRoute
        data class Delete(val expectedTagUidHex: String?, val allowErase: Boolean) : ReaderRoute
        data class UpdateHighscore(val character: TagCharacter, val expectedTagUidHex: String?) : ReaderRoute
        data object Disabled : ReaderRoute
    }

    private var nfcAdapter: NfcAdapter? = null
    private val nfcTagReader = NfcTagReader()
    private val nfcTagWriter = NfcTagWriter(nfcTagReader)

    private var scanUiState by mutableStateOf(ScanUiState())
    private var activeCharacter by mutableStateOf<TagCharacter?>(null)
    private var pendingHighscoreTarget by mutableStateOf<Int?>(null)
    private var highscoreSaveState by mutableStateOf(HighscoreSaveState.NONE)
    private var highscoreSaveStatus by mutableStateOf<String?>(null)
    private var isActivityResumed = false

    @Volatile
    private var currentReaderRoute: ReaderRoute = ReaderRoute.Scan

    private val readerCallback = NfcAdapter.ReaderCallback { tag ->
        when (val route = currentReaderRoute) {
            ReaderRoute.Scan -> {
                val result = nfcTagReader.readTag(tag)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && currentReaderRoute == ReaderRoute.Scan) {
                        applyReadResult(result)
                    }
                }
            }

            is ReaderRoute.Create -> {
                val result = nfcTagWriter.writeNewCharacter(
                    tag = tag,
                    character = route.character,
                    allowOverwrite = route.allowOverwrite
                )
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && currentReaderRoute == route) {
                        applyCreateWriteResult(result)
                    }
                }
            }

            is ReaderRoute.Delete -> {
                val result = nfcTagWriter.eraseTag(
                    tag = tag,
                    expectedTagUidHex = route.expectedTagUidHex,
                    allowErase = route.allowErase
                )
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && currentReaderRoute == route) {
                        applyDeleteResult(result)
                    }
                }
            }

            is ReaderRoute.UpdateHighscore -> {
                val result = nfcTagWriter.updateHighscore(
                    tag = tag,
                    character = route.character,
                    expectedTagUidHex = route.expectedTagUidHex
                )
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && currentReaderRoute == route) {
                        applyHighscoreWriteResult(result)
                    }
                }
            }

            ReaderRoute.Disabled -> Unit
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        restoreState(savedInstanceState)

        if (savedInstanceState == null) {
            handleNfcIntent(intent, enableReaderAfterward = false)
        }
        currentReaderRoute = computeDesiredReaderRoute()

        setContent {
            NfcHordeshooterTheme {
                val currentActive = activeCharacter
                BackHandler(enabled = currentActive != null || scanUiState.mode != ScannerMode.SCAN) {
                    if (currentActive != null) {
                        returnToScanner()
                    } else if (scanUiState.mode == ScannerMode.CREATE) {
                        closeCreator()
                    } else if (scanUiState.mode == ScannerMode.DELETE) {
                        closeDelete()
                    }
                }

                if (currentActive == null) {
                    ScanScreen(
                        uiState = scanUiState,
                        onStartGame = ::startGameWithCharacter,
                        onOpenCreator = ::openCreator,
                        onCloseCreator = ::closeCreator,
                        onSelectCreatorArchetype = ::selectCreatorArchetype,
                        onCreatorNameChanged = ::updateCreatorName,
                        onConfirmOverwrite = ::confirmCreatorOverwrite,
                        onCancelOverwrite = ::cancelCreatorOverwrite,
                        onOpenDelete = ::openDelete,
                        onCloseDelete = ::closeDelete,
                        onConfirmDelete = ::confirmDelete,
                        onCancelDelete = ::cancelDelete,
                        onOpenNfcSettings = ::openNfcSettings,
                        onSelectTestCharacter = if (BuildConfig.ALLOW_DEMO_CHARACTER_PICKER) {
                            { archetype ->
                                val demoCharacter = TagCharacter(
                                    tagUidHex = null,
                                    archetype = archetype,
                                    name = "${archetype.displayName} (Test)",
                                    highscore = 0,
                                    isWritable = false
                                )
                                scanUiState = scanUiState.copy(
                                    scanStatus = NfcScanStatus.TAG_SCANNED,
                                    scannedCharacter = demoCharacter,
                                    statusDetail = "Debug test character loaded (no NFC tag)."
                                )
                            }
                        } else {
                            null
                        },
                        onClearTestCharacter = if (BuildConfig.ALLOW_DEMO_CHARACTER_PICKER) {
                            {
                                scanUiState = scanUiState.copy(
                                    scannedCharacter = null,
                                    statusDetail = "Test character data cleared."
                                )
                                refreshNfcAvailability()
                                syncReaderRouteAndMode()
                            }
                        } else {
                            null
                        }
                    )
                } else {
                    GameScreen(
                        character = currentActive,
                        highscoreSaveState = highscoreSaveState,
                        highscoreSaveStatus = highscoreSaveStatus,
                        onRunEnded = { runScore ->
                            handleRunEnded(currentActive, runScore)
                        },
                        onRestartRun = {
                            pendingHighscoreTarget = null
                            highscoreSaveState = HighscoreSaveState.NONE
                            highscoreSaveStatus = null
                            syncReaderRouteAndMode()
                        },
                        onBackToScanner = ::returnToScanner
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        refreshNfcAvailability()
        if (activeCharacter != null &&
            pendingHighscoreTarget != null &&
            nfcAdapter?.isEnabled == true &&
            highscoreSaveState == HighscoreSaveState.ERROR
        ) {
            highscoreSaveState = HighscoreSaveState.PENDING
            highscoreSaveStatus = "Hold your NFC tag to the device to save ($pendingHighscoreTarget)"
        }
        syncReaderRouteAndMode()
    }

    override fun onPause() {
        super.onPause()
        isActivityResumed = false
        disableNfcReaderMode()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNfcIntent(intent, enableReaderAfterward = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SCAN_MODE, scanUiState.mode.name)
        outState.putString(KEY_CREATOR_ARCHETYPE, scanUiState.creatorState.selectedArchetype.name)
        outState.putString(KEY_CREATOR_NAME, scanUiState.creatorState.characterName)
        saveTagCharacter(outState, PREFIX_SCANNED, scanUiState.scannedCharacter)
        saveTagCharacter(outState, PREFIX_ACTIVE, activeCharacter)
        outState.putInt(KEY_PENDING_HIGHSCORE_TARGET, pendingHighscoreTarget ?: -1)
        outState.putString(KEY_HIGHSCORE_SAVE_STATE, highscoreSaveState.name)
        outState.putString(KEY_HIGHSCORE_SAVE_STATUS, highscoreSaveStatus)
    }

    private fun restoreState(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) return

        val restoredMode = savedInstanceState.getString(KEY_SCAN_MODE)
            ?.let { name -> ScannerMode.entries.firstOrNull { it.name == name } }
            ?: ScannerMode.SCAN

        val restoredArchetype = savedInstanceState.getString(KEY_CREATOR_ARCHETYPE)
            ?.let { name -> CharacterArchetype.entries.firstOrNull { it.name == name } }
            ?: CharacterArchetype.CYBER_RANGER
        val restoredCreatorName = savedInstanceState.getString(KEY_CREATOR_NAME).orEmpty()

        val restoredScanned = restoreTagCharacter(savedInstanceState, PREFIX_SCANNED)
        activeCharacter = restoreTagCharacter(savedInstanceState, PREFIX_ACTIVE)
        val savedTarget = savedInstanceState.getInt(KEY_PENDING_HIGHSCORE_TARGET, -1)
        pendingHighscoreTarget = savedTarget.takeIf { it >= 0 }
        highscoreSaveState = savedInstanceState.getString(KEY_HIGHSCORE_SAVE_STATE)
            ?.let { name -> HighscoreSaveState.entries.firstOrNull { it.name == name } }
            ?: HighscoreSaveState.NONE
        highscoreSaveStatus = savedInstanceState.getString(KEY_HIGHSCORE_SAVE_STATUS)

        scanUiState = ScanUiState(
            mode = restoredMode,
            scanStatus = if (restoredScanned != null) {
                NfcScanStatus.TAG_SCANNED
            } else {
                NfcScanStatus.WAITING_FOR_TAG
            },
            scannedCharacter = restoredScanned,
            creatorState = CharacterCreatorState(
                selectedArchetype = restoredArchetype,
                characterName = restoredCreatorName
            )
        )
    }

    private fun saveTagCharacter(outState: Bundle, prefix: String, character: TagCharacter?) {
        outState.putBoolean("${prefix}_present", character != null)
        if (character == null) return
        outState.putString("${prefix}_uid", character.tagUidHex)
        outState.putString("${prefix}_archetype", character.archetype.name)
        outState.putString("${prefix}_name", character.name)
        outState.putInt("${prefix}_highscore", character.highscore)
        outState.putBoolean("${prefix}_writable", character.isWritable)
    }

    private fun restoreTagCharacter(savedInstanceState: Bundle, prefix: String): TagCharacter? {
        if (!savedInstanceState.getBoolean("${prefix}_present", false)) return null
        val archetype = savedInstanceState.getString("${prefix}_archetype")
            ?.let { name -> CharacterArchetype.entries.firstOrNull { it.name == name } }
            ?: return null
        val name = savedInstanceState.getString("${prefix}_name") ?: archetype.displayName
        val highscore = savedInstanceState.getInt("${prefix}_highscore", 0).coerceAtLeast(0)
        val uid = savedInstanceState.getString("${prefix}_uid")
        val isWritable = savedInstanceState.getBoolean("${prefix}_writable", true)
        return TagCharacter(
            tagUidHex = uid,
            archetype = archetype,
            name = name,
            highscore = highscore,
            isWritable = isWritable
        )
    }

    private fun startGameWithCharacter(character: TagCharacter) {
        activeCharacter = character
        pendingHighscoreTarget = null
        highscoreSaveState = HighscoreSaveState.NONE
        highscoreSaveStatus = null
        syncReaderRouteAndMode()
    }

    private fun handleRunEnded(current: TagCharacter, runScore: Int) {
        if (runScore <= current.highscore) {
            pendingHighscoreTarget = null
            highscoreSaveState = HighscoreSaveState.NONE
            highscoreSaveStatus = null
        } else if (current.tagUidHex == null && !current.isWritable) {
            // Tagless demo character: update session highscore only without treating as a locked tag error.
            val updated = current.copy(highscore = runScore)
            activeCharacter = updated
            scanUiState = scanUiState.copy(scannedCharacter = updated)
            pendingHighscoreTarget = null
            highscoreSaveState = HighscoreSaveState.INFO
            highscoreSaveStatus = "Demo character (no NFC tag) — highscore kept for this session only."
        } else if (!current.isWritable) {
            pendingHighscoreTarget = null
            highscoreSaveState = HighscoreSaveState.ERROR
            highscoreSaveStatus = "Tag is not writable — highscore could not be saved."
        } else {
            val adapter = nfcAdapter
            pendingHighscoreTarget = runScore
            if (adapter == null || !adapter.isEnabled) {
                highscoreSaveState = HighscoreSaveState.ERROR
                highscoreSaveStatus = if (adapter == null) {
                    "NFC is not supported — highscore could not be saved to tag."
                } else {
                    "NFC is disabled — enable NFC and hold your tag to save ($runScore)."
                }
            } else {
                highscoreSaveState = HighscoreSaveState.PENDING
                highscoreSaveStatus = "Hold your NFC tag to the device to save ($runScore)"
            }
        }
        syncReaderRouteAndMode()
    }

    private fun returnToScanner() {
        activeCharacter = null
        pendingHighscoreTarget = null
        highscoreSaveState = HighscoreSaveState.NONE
        highscoreSaveStatus = null
        refreshNfcAvailability()
        syncReaderRouteAndMode()
    }

    private fun openCreator() {
        scanUiState = scanUiState.copy(
            mode = ScannerMode.CREATE,
            creatorState = CharacterCreatorState(
                selectedArchetype = scanUiState.creatorState.selectedArchetype
            ),
            statusDetail = null
        )
        syncReaderRouteAndMode()
    }

    private fun closeCreator() {
        scanUiState = scanUiState.copy(
            mode = ScannerMode.SCAN,
            creatorState = CharacterCreatorState(
                selectedArchetype = scanUiState.creatorState.selectedArchetype
            )
        )
        refreshNfcAvailability()
        syncReaderRouteAndMode()
    }

    private fun selectCreatorArchetype(archetype: CharacterArchetype) {
        scanUiState = scanUiState.copy(
            creatorState = scanUiState.creatorState.copy(
                selectedArchetype = archetype,
                confirmOverwriteCharacter = null,
                allowOverwrite = false,
                writeFeedback = null
            )
        )
        syncReaderRouteAndMode()
    }

    private fun updateCreatorName(name: String) {
        scanUiState = scanUiState.copy(
            creatorState = scanUiState.creatorState.copy(
                characterName = name,
                confirmOverwriteCharacter = null,
                allowOverwrite = false,
                writeFeedback = null
            )
        )
        syncReaderRouteAndMode()
    }

    private fun confirmCreatorOverwrite() {
        scanUiState = scanUiState.copy(
            creatorState = scanUiState.creatorState.copy(
                confirmOverwriteCharacter = null,
                allowOverwrite = true,
                writeFeedback = null
            )
        )
        syncReaderRouteAndMode()
    }

    private fun cancelCreatorOverwrite() {
        scanUiState = scanUiState.copy(
            creatorState = scanUiState.creatorState.copy(
                confirmOverwriteCharacter = null,
                allowOverwrite = false,
                writeFeedback = "Overwrite canceled."
            )
        )
        syncReaderRouteAndMode()
    }

    private fun openDelete() {
        scanUiState = scanUiState.copy(
            mode = ScannerMode.DELETE,
            deleteState = TagDeleteState(),
            statusDetail = null
        )
        syncReaderRouteAndMode()
    }

    private fun closeDelete() {
        scanUiState = scanUiState.copy(
            mode = ScannerMode.SCAN,
            deleteState = TagDeleteState()
        )
        refreshNfcAvailability()
        syncReaderRouteAndMode()
    }

    private fun confirmDelete() {
        scanUiState = scanUiState.copy(
            deleteState = scanUiState.deleteState.copy(
                confirmCharacter = null,
                confirmUnknownData = false,
                allowErase = true,
                feedbackMessage = null,
                isFeedbackError = false
            )
        )
        syncReaderRouteAndMode()
    }

    private fun cancelDelete() {
        scanUiState = scanUiState.copy(
            deleteState = TagDeleteState(
                feedbackMessage = "Delete canceled.",
                isFeedbackError = false
            )
        )
        syncReaderRouteAndMode()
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

            scanUiState.scannedCharacter != null -> scanUiState.copy(
                scanStatus = NfcScanStatus.TAG_SCANNED,
                statusDetail = null
            )

            scanUiState.scanStatus == NfcScanStatus.BLANK_TAG_DETECTED -> scanUiState.copy(
                scanStatus = NfcScanStatus.BLANK_TAG_DETECTED
            )

            else -> scanUiState.copy(
                scanStatus = NfcScanStatus.WAITING_FOR_TAG,
                statusDetail = null
            )
        }
    }

    private fun computeDesiredReaderRoute(): ReaderRoute {
        val currentActive = activeCharacter
        if (currentActive != null) {
            val targetScore = pendingHighscoreTarget
            return if (targetScore != null && targetScore > currentActive.highscore) {
                ReaderRoute.UpdateHighscore(
                    character = currentActive.copy(highscore = targetScore),
                    expectedTagUidHex = currentActive.tagUidHex
                )
            } else {
                ReaderRoute.Disabled
            }
        }

        if (scanUiState.mode == ScannerMode.CREATE) {
            val creator = scanUiState.creatorState
            if (!creator.isInputValid || creator.confirmOverwriteCharacter != null) {
                return ReaderRoute.Disabled
            }
            val draft = TagCharacter(
                tagUidHex = null,
                archetype = creator.selectedArchetype,
                name = creator.sanitizedName,
                highscore = 0,
                isWritable = true
            )
            return ReaderRoute.Create(
                character = draft,
                allowOverwrite = creator.allowOverwrite
            )
        }

        if (scanUiState.mode == ScannerMode.DELETE) {
            val deleteState = scanUiState.deleteState
            if (deleteState.awaitingConfirmation) {
                return ReaderRoute.Disabled
            }
            return ReaderRoute.Delete(
                expectedTagUidHex = deleteState.pendingTagUidHex,
                allowErase = deleteState.allowErase
            )
        }

        return ReaderRoute.Scan
    }

    private fun syncReaderRouteAndMode() {
        val route = computeDesiredReaderRoute()
        currentReaderRoute = route
        if (isActivityResumed) {
            // Reader-Mode im Vordergrund aktiv halten (stumm bei Disabled), damit Android
            // keinen NDEF_DISCOVERED-System-Dispatch auslöst, solange ein Tag anliegt.
            enableNfcReaderMode(silent = route == ReaderRoute.Disabled)
        }
    }

    private fun enableNfcReaderMode(silent: Boolean = false) {
        val adapter = nfcAdapter ?: return
        if (!adapter.isEnabled || isFinishing || isDestroyed) return

        val flags = if (silent) {
            READER_MODE_FLAGS or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        } else {
            READER_MODE_FLAGS
        }

        try {
            adapter.enableReaderMode(
                this,
                readerCallback,
                flags,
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

    private fun handleNfcIntent(intent: Intent?, enableReaderAfterward: Boolean) {
        val result = nfcTagReader.readIntent(intent) ?: return
        setIntent(Intent())
        if (activeCharacter != null || scanUiState.mode != ScannerMode.SCAN) {
            return
        }
        applyReadResult(result)
        if (enableReaderAfterward) {
            syncReaderRouteAndMode()
        }
    }

    private fun applyReadResult(result: NfcReadResult) {
        scanUiState = when (result) {
            is NfcReadResult.Success -> scanUiState.copy(
                scanStatus = NfcScanStatus.TAG_SCANNED,
                scannedCharacter = result.character,
                statusDetail = null
            )

            is NfcReadResult.BlankOrUnconfiguredTag -> scanUiState.copy(
                scanStatus = NfcScanStatus.BLANK_TAG_DETECTED,
                scannedCharacter = null,
                statusDetail = null
            )

            is NfcReadResult.InvalidData -> scanUiState.copy(
                scanStatus = NfcScanStatus.SCAN_ERROR,
                scannedCharacter = null,
                statusDetail = result.message
            )

            is NfcReadResult.ReadInterrupted -> scanUiState.copy(
                scanStatus = NfcScanStatus.SCAN_ERROR,
                statusDetail = result.message
            )
        }
    }

    private fun applyCreateWriteResult(result: NfcWriteResult) {
        when (result) {
            is NfcWriteResult.Success -> {
                scanUiState = ScanUiState(
                    mode = ScannerMode.SCAN,
                    scanStatus = NfcScanStatus.TAG_SCANNED,
                    scannedCharacter = result.character,
                    creatorState = CharacterCreatorState(
                        selectedArchetype = result.character.archetype
                    )
                )
            }

            is NfcWriteResult.TagAlreadyHasCharacter -> {
                scanUiState = scanUiState.copy(
                    creatorState = scanUiState.creatorState.copy(
                        confirmOverwriteCharacter = result.existingCharacter,
                        allowOverwrite = false,
                        writeFeedback = null
                    )
                )
            }

            NfcWriteResult.TagReadOnly -> {
                setCreatorFeedback("Tag is not writable.")
            }

            is NfcWriteResult.InsufficientCapacity -> {
                setCreatorFeedback(
                    "Tag capacity too small (${result.requiredBytes}/${result.maxBytes} bytes)."
                )
            }

            NfcWriteResult.UnsupportedTag -> {
                setCreatorFeedback("Unsupported NFC tag (NDEF or NdefFormatable required).")
            }

            is NfcWriteResult.WriteInterrupted -> {
                setCreatorFeedback(result.message)
            }

            is NfcWriteResult.WrongTag -> {
                setCreatorFeedback("Wrong NFC tag detected.")
            }
        }
        syncReaderRouteAndMode()
    }

    private fun applyHighscoreWriteResult(result: NfcWriteResult) {
        when (result) {
            is NfcWriteResult.Success -> {
                activeCharacter = result.character
                scanUiState = scanUiState.copy(scannedCharacter = result.character)
                pendingHighscoreTarget = null
                highscoreSaveState = HighscoreSaveState.SAVED
                highscoreSaveStatus = "New highscore (${result.character.highscore}) saved to NFC tag."
            }

            is NfcWriteResult.WrongTag -> {
                highscoreSaveState = HighscoreSaveState.ERROR
                highscoreSaveStatus = "Wrong NFC tag! Hold '${activeCharacter?.name}' to save."
            }

            NfcWriteResult.TagReadOnly -> {
                pendingHighscoreTarget = null
                highscoreSaveState = HighscoreSaveState.ERROR
                highscoreSaveStatus = "Tag is not writable."
            }

            is NfcWriteResult.InsufficientCapacity -> {
                pendingHighscoreTarget = null
                highscoreSaveState = HighscoreSaveState.ERROR
                highscoreSaveStatus = "Tag capacity too small (${result.requiredBytes}/${result.maxBytes} bytes)."
            }

            NfcWriteResult.UnsupportedTag -> {
                pendingHighscoreTarget = null
                highscoreSaveState = HighscoreSaveState.ERROR
                highscoreSaveStatus = "Unsupported NFC tag."
            }

            is NfcWriteResult.WriteInterrupted -> {
                highscoreSaveState = HighscoreSaveState.ERROR
                highscoreSaveStatus = result.message
            }

            is NfcWriteResult.TagAlreadyHasCharacter -> Unit
        }
        syncReaderRouteAndMode()
    }

    private fun applyDeleteResult(result: NfcEraseResult) {
        when (result) {
            is NfcEraseResult.Success -> {
                val clearedScanned = if (
                    result.tagUidHex != null &&
                    scanUiState.scannedCharacter?.tagUidHex == result.tagUidHex
                ) {
                    null
                } else {
                    scanUiState.scannedCharacter
                }
                scanUiState = ScanUiState(
                    mode = ScannerMode.SCAN,
                    scanStatus = if (clearedScanned != null) {
                        NfcScanStatus.TAG_SCANNED
                    } else {
                        NfcScanStatus.BLANK_TAG_DETECTED
                    },
                    scannedCharacter = clearedScanned,
                    creatorState = CharacterCreatorState(
                        selectedArchetype = scanUiState.creatorState.selectedArchetype
                    ),
                    statusDetail = "Saved tag data deleted — tag is now blank."
                )
            }

            is NfcEraseResult.ConfirmRequired -> {
                scanUiState = scanUiState.copy(
                    deleteState = TagDeleteState(
                        pendingTagUidHex = result.tagUidHex,
                        confirmCharacter = result.existingCharacter,
                        confirmUnknownData = result.hasUnknownData,
                        allowErase = false
                    )
                )
            }

            NfcEraseResult.AlreadyBlank -> {
                scanUiState = scanUiState.copy(
                    deleteState = TagDeleteState(
                        feedbackMessage = "Tag is already blank (no saved data found).",
                        isFeedbackError = false
                    )
                )
            }

            is NfcEraseResult.WrongTag -> {
                scanUiState = scanUiState.copy(
                    deleteState = scanUiState.deleteState.copy(
                        feedbackMessage = "Wrong NFC tag! Hold the same tag to confirm deletion.",
                        isFeedbackError = true
                    )
                )
            }

            NfcEraseResult.TagReadOnly -> {
                scanUiState = scanUiState.copy(
                    deleteState = TagDeleteState(
                        feedbackMessage = "Tag is not writable — saved data cannot be deleted.",
                        isFeedbackError = true
                    )
                )
            }

            NfcEraseResult.UnsupportedTag -> {
                scanUiState = scanUiState.copy(
                    deleteState = TagDeleteState(
                        feedbackMessage = "Unsupported NFC tag (NDEF required).",
                        isFeedbackError = true
                    )
                )
            }

            is NfcEraseResult.EraseInterrupted -> {
                scanUiState = scanUiState.copy(
                    deleteState = scanUiState.deleteState.copy(
                        feedbackMessage = result.message,
                        isFeedbackError = true
                    )
                )
            }
        }
        syncReaderRouteAndMode()
    }

    private fun setCreatorFeedback(message: String) {
        scanUiState = scanUiState.copy(
            creatorState = scanUiState.creatorState.copy(
                writeFeedback = message
            )
        )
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

        private const val KEY_SCAN_MODE = "key_scan_mode"
        private const val KEY_CREATOR_ARCHETYPE = "key_creator_archetype"
        private const val KEY_CREATOR_NAME = "key_creator_name"
        private const val PREFIX_SCANNED = "scanned_char"
        private const val PREFIX_ACTIVE = "active_char"
        private const val KEY_PENDING_HIGHSCORE_TARGET = "key_pending_highscore_target"
        private const val KEY_HIGHSCORE_SAVE_STATE = "key_highscore_save_state"
        private const val KEY_HIGHSCORE_SAVE_STATUS = "key_highscore_save_status"
    }
}
