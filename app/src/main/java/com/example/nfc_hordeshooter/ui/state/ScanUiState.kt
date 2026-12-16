package com.example.nfc_hordeshooter.ui.state

import com.example.nfc_hordeshooter.data.CharacterProfile
import com.example.nfc_hordeshooter.nfc.CharacterIdSource

/**
 * Repräsentiert den aktuellen NFC-Scan-Status für die UI.
 */
enum class NfcScanStatus(val label: String, val description: String) {
    /** App wartet auf einen NFC-Tag im Reader-Modus. */
    WAITING_FOR_TAG(
        label = "Bereit zum Scannen",
        description = "Halte einen NFC-Charakter-Tag an die Rückseite des Geräts."
    ),

    /** Ein NFC-Tag wurde erfolgreich erkannt und ausgewertet. */
    TAG_SCANNED(
        label = "Tag erkannt",
        description = "Charakter erfolgreich über NFC geladen. Du kannst das Spiel starten."
    ),

    /** NFC-Hardware ist vorhanden, aber in den Systemeinstellungen deaktiviert. */
    NFC_DISABLED(
        label = "NFC deaktiviert",
        description = "Bitte aktiviere NFC in den Android-Einstellungen, um Tags zu scannen."
    ),

    /** Gerät besitzt keinen NFC-Chip. */
    NFC_UNSUPPORTED(
        label = "NFC nicht verfügbar",
        description = "Dieses Gerät unterstützt kein NFC."
    ),

    /** Beim Auslesen des Tags ist ein Fehler aufgetreten. */
    SCAN_ERROR(
        label = "Lesefehler",
        description = "Der NFC-Tag konnte nicht vollständig gelesen werden. Bitte erneut scannen."
    )
}

/**
 * Unveränderlicher UI-Zustand für [com.example.nfc_hordeshooter.ui.screens.ScanScreen].
 */
data class ScanUiState(
    val scanStatus: NfcScanStatus = NfcScanStatus.WAITING_FOR_TAG,
    val characterId: String? = null,
    val idSource: CharacterIdSource? = null,
    val characterProfile: CharacterProfile? = null,
    val isNewCharacter: Boolean = false,
    val statusDetail: String? = null
) {
    /** Der Start-Button ist erst aktiv, wenn eine gültige characterId und ein Profil vorliegen. */
    val canStartGame: Boolean
        get() = !characterId.isNullOrBlank() && characterProfile != null
}
