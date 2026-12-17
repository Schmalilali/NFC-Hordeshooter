package com.example.nfc_hordeshooter.nfc

import android.content.Intent
import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.os.Build
import android.os.Parcelable
import com.example.nfc_hordeshooter.data.TagCharacter
import java.io.IOException
import java.nio.charset.Charset

/**
 * Ergebnis eines NFC-Lesevorgangs.
 */
sealed interface NfcReadResult {
    /** Ein gültiger [TagCharacter] wurde aus den NDEF-Daten gelesen. */
    data class Success(val character: TagCharacter) : NfcReadResult

    /** Der Tag ist leer oder noch nicht für das Spiel beschrieben und kann im Creator provisioniert werden. */
    data class BlankOrUnconfiguredTag(val tagUidHex: String? = null) : NfcReadResult

    /** Der Tag enthält ungültige/beschädigte Daten oder wird nicht unterstützt. */
    data class InvalidData(val message: String) : NfcReadResult

    /** Der Lesevorgang wurde unterbrochen (z. B. Tag zu schnell weggezogen). */
    data class ReadInterrupted(val message: String) : NfcReadResult
}

/**
 * Liest NFC-Tags aus und dekodiert gespeicherte [TagCharacter]-Daten über [NfcTagCodec].
 *
 * Unterscheidet explizit zwischen:
 * - [NfcReadResult.Success]: Gültiger Charakter auf dem Tag gefunden
 * - [NfcReadResult.BlankOrUnconfiguredTag]: Leerer / unkonfigurierter Tag (direkter Einstieg in Creator)
 * - [NfcReadResult.InvalidData]: Ungültiges Format oder nicht unterstützter Tag
 * - [NfcReadResult.ReadInterrupted]: Lesevorgang unterbrochen
 */
class NfcTagReader {

    private sealed interface NdefReadOutcome {
        data class Texts(val values: List<String>, val isWritable: Boolean) : NdefReadOutcome
        data object Blank : NdefReadOutcome
        data class Invalid(val message: String) : NdefReadOutcome
        data class Interrupted(val message: String) : NdefReadOutcome
    }

    /**
     * Liest ein [Tag]-Objekt (z. B. aus `NfcAdapter.ReaderCallback`) synchron aus.
     * Sollte außerhalb des UI-Threads aufgerufen werden, da `ndef.connect()` I/O ausführt.
     */
    fun readTag(tag: Tag): NfcReadResult {
        val tagUidHex = formatTagId(tag.id)
        return when (val outcome = readNdefFromTag(tag)) {
            is NdefReadOutcome.Texts -> {
                decodeFirstCharacter(
                    ndefTexts = outcome.values,
                    tagUidHex = tagUidHex,
                    isWritable = outcome.isWritable
                )
            }

            NdefReadOutcome.Blank -> NfcReadResult.BlankOrUnconfiguredTag(tagUidHex)
            is NdefReadOutcome.Invalid -> NfcReadResult.InvalidData(outcome.message)
            is NdefReadOutcome.Interrupted -> NfcReadResult.ReadInterrupted(outcome.message)
        }
    }

    /**
     * Liest NFC-Daten aus einem eingehenden [Intent] (`onCreate` oder `onNewIntent`)
     * ohne blockierende Tag-I/O auf dem UI-Thread.
     * Gibt `null` zurück, wenn der Intent keine NFC-NDEF-Tag-Aktion enthält.
     */
    fun readIntent(intent: Intent?): NfcReadResult? {
        if (intent == null || intent.action != NfcAdapter.ACTION_NDEF_DISCOVERED) {
            return null
        }

        val tag: Tag?
        val ndefMessages: List<NdefMessage>
        try {
            tag = extractTag(intent)
            ndefMessages = extractNdefMessages(intent)
        } catch (_: RuntimeException) {
            return NfcReadResult.InvalidData("Ungültige oder beschädigte NFC-Intent-Daten.")
        }

        val validTag = tag ?: return NfcReadResult.InvalidData("NFC-Intent ohne Hardware-Tag abgelehnt.")
        val tagUidHex = formatTagId(validTag.id)
            ?: return NfcReadResult.InvalidData("NFC-Tag besitzt keine gültige Hardware-UID.")

        val ndef = Ndef.get(validTag)
        val isWritable = ndef?.isWritable ?: true
        val ndefTextsFromIntent = ndefMessages.flatMap(::extractTextsFromMessage)
        val ndefTexts = ndefTextsFromIntent.ifEmpty {
            ndef?.cachedNdefMessage?.let(::extractTextsFromMessage).orEmpty()
        }

        return decodeFirstCharacter(
            ndefTexts = ndefTexts,
            tagUidHex = tagUidHex,
            isWritable = isWritable
        )
    }

    internal fun decodeFirstCharacter(
        ndefTexts: List<String>,
        tagUidHex: String?,
        isWritable: Boolean
    ): NfcReadResult {
        if (ndefTexts.isEmpty()) {
            return NfcReadResult.BlankOrUnconfiguredTag(tagUidHex)
        }

        val decoded = ndefTexts
            .asSequence()
            .mapNotNull { text ->
                NfcTagCodec.decode(
                    rawText = text,
                    tagUidHex = tagUidHex,
                    isWritable = isWritable
                )
            }
            .firstOrNull()

        return if (decoded != null) {
            NfcReadResult.Success(decoded)
        } else {
            NfcReadResult.InvalidData("NFC-Tag enthält kein gültiges Charakterformat.")
        }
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

    private fun readNdefFromTag(tag: Tag): NdefReadOutcome {
        val ndef = Ndef.get(tag)
        if (ndef == null) {
            return if (NdefFormatable.get(tag) != null) {
                NdefReadOutcome.Blank
            } else {
                NdefReadOutcome.Invalid("Tag unterstützt kein NDEF.")
            }
        }

        val isWritable = ndef.isWritable
        return try {
            ndef.connect()
            val message = ndef.ndefMessage ?: return NdefReadOutcome.Blank
            val texts = extractTextsFromMessage(message)
            if (texts.isEmpty()) {
                NdefReadOutcome.Blank
            } else {
                NdefReadOutcome.Texts(values = texts, isWritable = isWritable)
            }
        } catch (_: IOException) {
            NdefReadOutcome.Interrupted("NFC-Tag zu schnell weggezogen – bitte kurz ruhig halten.")
        } catch (_: FormatException) {
            NdefReadOutcome.Invalid("NFC-Tag ist fehlerhaft formatiert.")
        } catch (_: SecurityException) {
            NdefReadOutcome.Interrupted("NFC-Zugriff wurde unterbrochen.")
        } finally {
            try {
                ndef.close()
            } catch (_: IOException) {
                // Schließen darf keinen Absturz verursachen.
            }
        }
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
                Parcelable::class.java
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

    internal fun extractTextsFromMessage(message: NdefMessage): List<String> {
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

    companion object {
        internal const val MAX_NDEF_PAYLOAD_BYTES = 1024
        private const val MAX_TAG_UID_BYTES = 32
        private const val MAX_NDEF_RECORDS = 16
        private const val MAX_NDEF_MESSAGES = 8

        /**
         * Formatiert die binäre Tag-UID (max. 32 Bytes) als Großbuchstaben-Hex (`04A1B2`).
         */
        fun formatTagId(idBytes: ByteArray?): String? {
            if (idBytes == null || idBytes.isEmpty() || idBytes.size > MAX_TAG_UID_BYTES) return null
            return idBytes.joinToString(separator = "") { byte ->
                "%02X".format(byte.toInt() and 0xFF)
            }
        }
    }
}
