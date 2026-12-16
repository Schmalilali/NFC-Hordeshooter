package com.example.nfc_hordeshooter.nfc

import com.example.nfc_hordeshooter.data.CharacterArchetype
import com.example.nfc_hordeshooter.data.TagCharacter

/**
 * Kompakter UTF-8-Codec für Charakterdaten auf NFC-Tags (NTAG213-kompatibel, < 144 Bytes).
 *
 * Format: `v1|<archetypeKey>|<name>|<highscore>`
 * Beispiel: `v1|cyber_ranger|Blaze|1280`
 */
object NfcTagCodec {
    const val FORMAT_VERSION = "v1"
    const val DELIMITER = '|'
    const val MAX_NAME_LENGTH = 24
    const val MAX_PAYLOAD_BYTES = 144

    /**
     * Bereinigt einen eingegebenen Charakternamen (entfernt Steuerzeichen und Trennzeichen `|`)
     * und begrenzt die Länge auf [MAX_NAME_LENGTH].
     */
    fun sanitizeName(rawName: String): String {
        return rawName
            .filterNot { ch -> ch.isISOControl() || ch == DELIMITER }
            .trim()
            .take(MAX_NAME_LENGTH)
            .trim()
    }

    /**
     * Kodiert einen [TagCharacter] in das kompakte Tag-Textformat.
     */
    fun encode(character: TagCharacter): String {
        val safeName = sanitizeName(character.name)
            .ifEmpty { character.archetype.displayName }
        val safeHighscore = character.highscore.coerceAtLeast(0)
        return "$FORMAT_VERSION$DELIMITER${character.archetype.tagKey}$DELIMITER$safeName$DELIMITER$safeHighscore"
    }

    /**
     * Dekodiert einen NDEF-Text in einen [TagCharacter] oder gibt `null` zurück,
     * falls Version, Archetyp oder Highscore ungültig sind.
     */
    fun decode(
        rawText: String,
        tagUidHex: String? = null,
        isWritable: Boolean = true
    ): TagCharacter? {
        val cleaned = rawText
            .filterNot { ch -> ch.isISOControl() }
            .trim()
        if (cleaned.isEmpty() || cleaned.toByteArray(Charsets.UTF_8).size > MAX_PAYLOAD_BYTES) {
            return null
        }

        val parts = cleaned.split(DELIMITER)
        if (parts.size != 4) return null
        if (parts[0].trim() != FORMAT_VERSION) return null

        val archetype = CharacterArchetype.fromTagKey(parts[1]) ?: return null
        val name = sanitizeName(parts[2]).ifEmpty { archetype.displayName }
        val highscore = parts[3].trim().toIntOrNull()?.takeIf { it >= 0 } ?: return null

        return TagCharacter(
            tagUidHex = tagUidHex,
            archetype = archetype,
            name = name,
            highscore = highscore,
            isWritable = isWritable
        )
    }
}
