package com.example.nfc_hordeshooter.ui.state

import com.example.nfc_hordeshooter.data.CharacterArchetype
import com.example.nfc_hordeshooter.data.TagCharacter
import com.example.nfc_hordeshooter.nfc.NfcTagCodec

/**
 * Aktiver Modus des Scanner-Bildschirms.
 */
enum class ScannerMode {
    SCAN,
    CREATE,
    DELETE
}

/**
 * Repräsentiert den aktuellen NFC-Scan-Status für die UI.
 */
enum class NfcScanStatus(val label: String, val description: String) {
    /** App wartet auf einen NFC-Tag im Reader-Modus. */
    WAITING_FOR_TAG(
        label = "Ready to Scan",
        description = "Hold a character NFC tag to the back of your device."
    ),

    /** Ein NFC-Tag mit gültigem Charakter wurde erkannt. */
    TAG_SCANNED(
        label = "Character Loaded",
        description = "Tag character loaded via NFC. Tap Start Game to play."
    ),

    /** Ein leerer oder unkonfigurierter Tag wurde erkannt. */
    BLANK_TAG_DETECTED(
        label = "Blank Tag Detected",
        description = "This NFC tag has no character yet. Create a new character on this tag."
    ),

    /** NFC-Hardware ist vorhanden, aber in den Systemeinstellungen deaktiviert. */
    NFC_DISABLED(
        label = "NFC Disabled",
        description = "Please enable NFC in Android settings to scan or write character tags."
    ),

    /** Gerät besitzt keinen NFC-Chip. */
    NFC_UNSUPPORTED(
        label = "NFC Unavailable",
        description = "This device does not support NFC."
    ),

    /** Beim Auslesen des Tags ist ein Fehler aufgetreten. */
    SCAN_ERROR(
        label = "Read Error",
        description = "Could not read the NFC tag. Please hold the tag steady and try again."
    )
}

/**
 * Zustand des In-App Character Creators zum Beschreiben neuer/leerer NFC-Tags.
 */
data class CharacterCreatorState(
    val selectedArchetype: CharacterArchetype = CharacterArchetype.CYBER_RANGER,
    val characterName: String = "",
    val confirmOverwriteCharacter: TagCharacter? = null,
    val allowOverwrite: Boolean = false,
    val writeFeedback: String? = null
) {
    val sanitizedName: String
        get() = NfcTagCodec.sanitizeName(characterName)

    val isInputValid: Boolean
        get() = sanitizedName.isNotEmpty()
}

/**
 * Zustand für das Löschen gespeicherter Daten auf einem NFC-Tag.
 */
data class TagDeleteState(
    val pendingTagUidHex: String? = null,
    val confirmCharacter: TagCharacter? = null,
    val confirmUnknownData: Boolean = false,
    val allowErase: Boolean = false,
    val feedbackMessage: String? = null,
    val isFeedbackError: Boolean = false
) {
    val awaitingConfirmation: Boolean
        get() = confirmCharacter != null || confirmUnknownData
}

/**
 * Unveränderlicher UI-Zustand für [com.example.nfc_hordeshooter.ui.screens.ScanScreen].
 */
data class ScanUiState(
    val mode: ScannerMode = ScannerMode.SCAN,
    val scanStatus: NfcScanStatus = NfcScanStatus.WAITING_FOR_TAG,
    val scannedCharacter: TagCharacter? = null,
    val creatorState: CharacterCreatorState = CharacterCreatorState(),
    val deleteState: TagDeleteState = TagDeleteState(),
    val statusDetail: String? = null
) {
    val canStartGame: Boolean
        get() = mode == ScannerMode.SCAN && scannedCharacter != null
}
