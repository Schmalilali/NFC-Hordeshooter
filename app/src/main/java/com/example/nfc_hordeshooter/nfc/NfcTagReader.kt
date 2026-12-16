package com.example.nfc_hordeshooter.nfc

import android.content.Intent
import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Build
import java.io.IOException
import java.nio.charset.Charset

/**
 * Herkunft der ausgelesenen `characterId`.
 */
enum class CharacterIdSource {
    /** Aus einem NDEF-Text-Record auf dem Tag gelesen. */
    NDEF_TEXT,

    /** Aus der eindeutigen Hardware-UID des NFC-Tags abgeleitet (Fallback). */
    TAG_ID
}

/**
 * Ergebnis eines NFC-Lesevorgangs.
 */
sealed interface NfcReadResult {
    /**
     * Tag wurde erfolgreich ausgelesen und eine eindeutige [characterId] ermittelt.
     */
    data class Success(
        val characterId: String,
        val source: CharacterIdSource,
        val tagUidHex: String?
    ) : NfcReadResult

    /**
     * Tag konnte nicht in eine gültige characterId überführt werden.
     */
    data class Error(val message: String) : NfcReadResult
}

/**
 * Kapselt das Auslesen von NFC-Tags und das Extrahieren einer eindeutigen `characterId`.
 *
 * Priorität beim Auslesen:
 * 1. NDEF-Text-Record (RTD_TEXT oder MIME `text/plain`)
 * 2. Hardware-Tag-ID (`tag.id`) als eindeutiger Hex-Fallback im Format `TAG-<HEX>`
 *
 * Enthält Längenbegrenzungen und Steuerzeichen-Filter zum Schutz vor manipulierten Tags/Intents.
 */
class NfcTagReader {

    /**
     * Liest ein [Tag]-Objekt (z. B. aus `NfcAdapter.ReaderCallback`) synchron aus.
     * Sollte außerhalb des UI-Threads aufgerufen werden, da `ndef.connect()` I/O ausführt.
     */
    fun readTag(tag: Tag): NfcReadResult {
        val ndefTexts = readNdefTextsFromTag(tag)
        return resolveCharacterId(ndefTexts = ndefTexts, tagIdBytes = tag.id)
            ?: NfcReadResult.Error("NFC-Tag enthält weder NDEF-Text noch eine gültige Tag-ID.")
    }

    /**
     * Liest NFC-Daten aus einem eingehenden [Intent] (`onCreate` oder `onNewIntent`).
     * Gibt `null` zurück, wenn der Intent keine NFC-Tag-Aktion enthält.
     */
    fun readIntent(intent: Intent?): NfcReadResult? {
        if (intent == null || !isNfcAction(intent.action)) {
            return null
        }

        val ndefMessages = extractNdefMessages(intent)
        val ndefTexts = ndefMessages.flatMap(::extractTextsFromMessage)
        val tag = extractTag(intent)

        val resolvedFromIntent = resolveCharacterId(
            ndefTexts = ndefTexts,
            tagIdBytes = tag?.id
        )
        if (resolvedFromIntent != null && ndefTexts.isNotEmpty()) {
            return resolvedFromIntent
        }

        if (tag != null) {
            return readTag(tag)
        }

        return resolvedFromIntent
            ?: NfcReadResult.Error("NFC-Intent erkannt, aber keine Tag-Daten gefunden.")
    }

    /**
     * Ermittelt die `characterId` aus bereits geparsten NDEF-Texten oder der rohen Tag-ID.
     */
    internal fun resolveCharacterId(
        ndefTexts: List<String>,
        tagIdBytes: ByteArray?
    ): NfcReadResult.Success? {
        val tagUidHex = formatTagId(tagIdBytes)

        val characterFromNdef = ndefTexts
            .asSequence()
            .mapNotNull(::normalizeCharacterIdFromText)
            .firstOrNull()

        if (characterFromNdef != null) {
            return NfcReadResult.Success(
                characterId = characterFromNdef,
                source = CharacterIdSource.NDEF_TEXT,
                tagUidHex = tagUidHex
            )
        }

        if (tagUidHex != null) {
            return NfcReadResult.Success(
                characterId = "TAG-$tagUidHex",
                source = CharacterIdSource.TAG_ID,
                tagUidHex = tagUidHex
            )
        }

        return null
    }

    /**
     * Parst das Payload-Byte-Array eines NFC-Forum-RTD-Text-Records mit Längenbegrenzung.
     */
    internal fun parseRtdTextPayload(payload: ByteArray): String? {
        if (payload.isEmpty() || payload.size > MAX_NDEF_PAYLOAD_BYTES) return null

        val statusByte = payload[0].toInt() and 0xFF
        val isUtf16 = (statusByte and 0x80) != 0
        val languageCodeLength = statusByte and 0x3F
        val textStartIndex = 1 + languageCodeLength

        if (textStartIndex >= payload.size) return null

        val charset: Charset = if (isUtf16) Charsets.UTF_16 else Charsets.UTF_8
        return String(
            bytes = payload,
            offset = textStartIndex,
            length = payload.size - textStartIndex,
            charset = charset
        ).trim().takeIf { it.isNotEmpty() }
    }

    /**
     * Formatiert die binäre Tag-UID (max. 32 Bytes) als Großbuchstaben-Hex (`04A1B2`).
     */
    internal fun formatTagId(idBytes: ByteArray?): String? {
        if (idBytes == null || idBytes.isEmpty() || idBytes.size > MAX_TAG_UID_BYTES) return null
        return idBytes.joinToString(separator = "") { byte ->
            "%02X".format(byte.toInt() and 0xFF)
        }
    }

    /**
     * Normalisiert einen gelesenen NDEF-Text zu einer sicheren, längenbegrenzten `characterId`.
     * Entfernt Steuerzeichen und begrenzt die Länge auf [MAX_CHARACTER_ID_LENGTH].
     */
    internal fun normalizeCharacterIdFromText(rawText: String): String? {
        val withoutControlChars = rawText
            .filterNot { ch -> ch.isISOControl() }
            .trim()
        if (withoutControlChars.isEmpty()) return null

        val prefixes = listOf("characterId:", "characterId=", "character:", "id:")
        var candidate = withoutControlChars
        for (prefix in prefixes) {
            if (withoutControlChars.startsWith(prefix, ignoreCase = true)) {
                candidate = withoutControlChars.substring(prefix.length).trim()
                break
            }
        }

        return candidate
            .take(MAX_CHARACTER_ID_LENGTH)
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    private fun readNdefTextsFromTag(tag: Tag): List<String> {
        val ndef = Ndef.get(tag) ?: return emptyList()

        ndef.cachedNdefMessage?.let { cached ->
            val texts = extractTextsFromMessage(cached)
            if (texts.isNotEmpty()) return texts
        }

        return try {
            ndef.connect()
            val message = ndef.ndefMessage ?: return emptyList()
            extractTextsFromMessage(message)
        } catch (_: IOException) {
            emptyList()
        } catch (_: FormatException) {
            emptyList()
        } catch (_: SecurityException) {
            emptyList()
        } finally {
            try {
                ndef.close()
            } catch (_: IOException) {
                // Schließen darf keinen Absturz verursachen.
            }
        }
    }

    private fun extractTextsFromMessage(message: NdefMessage): List<String> {
        return message.records
            .asSequence()
            .take(MAX_NDEF_RECORDS)
            .mapNotNull(::extractTextFromRecord)
            .toList()
    }

    private fun extractTextFromRecord(record: NdefRecord): String? {
        val payload = record.payload
        if (payload.size > MAX_NDEF_PAYLOAD_BYTES) return null

        return when {
            record.tnf == NdefRecord.TNF_WELL_KNOWN &&
                record.type.contentEquals(NdefRecord.RTD_TEXT) -> {
                parseRtdTextPayload(payload)
            }

            record.tnf == NdefRecord.TNF_MIME_MEDIA &&
                record.toMimeType()?.equals("text/plain", ignoreCase = true) == true -> {
                String(payload, Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
            }

            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun isNfcAction(action: String?): Boolean {
        return action == NfcAdapter.ACTION_NDEF_DISCOVERED ||
            action == NfcAdapter.ACTION_TECH_DISCOVERED ||
            action == NfcAdapter.ACTION_TAG_DISCOVERED
    }

    private fun extractTag(intent: Intent): Tag? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        }
    }

    private fun extractNdefMessages(intent: Intent): List<NdefMessage> {
        val rawMessages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayExtra(
                NfcAdapter.EXTRA_NDEF_MESSAGES,
                NdefMessage::class.java
            )
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
        } ?: return emptyList()

        return rawMessages
            .asSequence()
            .take(MAX_NDEF_MESSAGES)
            .filterIsInstance<NdefMessage>()
            .toList()
    }

    companion object {
        internal const val MAX_CHARACTER_ID_LENGTH = 64
        internal const val MAX_NDEF_PAYLOAD_BYTES = 1024
        private const val MAX_TAG_UID_BYTES = 32
        private const val MAX_NDEF_RECORDS = 16
        private const val MAX_NDEF_MESSAGES = 8
    }
}
