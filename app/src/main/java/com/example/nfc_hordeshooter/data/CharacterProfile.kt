package com.example.nfc_hordeshooter.data

/**
 * Tag-gestütztes Charaktermodell, das direkt aus einem NFC-Tag gelesen
 * und bei neuem Highscore zurück auf den Tag geschrieben wird.
 */
data class TagCharacter(
    val tagUidHex: String? = null,
    val archetype: CharacterArchetype,
    val name: String,
    val highscore: Int = 0,
    val isWritable: Boolean = true
)
