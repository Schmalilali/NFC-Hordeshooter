package com.example.nfc_hordeshooter.nfc

import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import com.example.nfc_hordeshooter.data.TagCharacter
import java.io.IOException

/**
 * Ergebnis eines NFC-Schreibvorgangs.
 */
sealed interface NfcWriteResult {
    data class Success(val character: TagCharacter) : NfcWriteResult
    data class TagAlreadyHasCharacter(val existingCharacter: TagCharacter) : NfcWriteResult
    data class WrongTag(val expectedUidHex: String, val actualUidHex: String?) : NfcWriteResult
    data object TagReadOnly : NfcWriteResult
    data class InsufficientCapacity(val requiredBytes: Int, val maxBytes: Int) : NfcWriteResult
    data object UnsupportedTag : NfcWriteResult
    data class WriteInterrupted(val message: String) : NfcWriteResult
}

/**
 * Ergebnis beim Löschen gespeicherter Daten auf einem NFC-Tag.
 */
sealed interface NfcEraseResult {
    data class Success(val tagUidHex: String?) : NfcEraseResult
    data class ConfirmRequired(
        val tagUidHex: String?,
        val existingCharacter: TagCharacter?,
        val hasUnknownData: Boolean
    ) : NfcEraseResult
    data object AlreadyBlank : NfcEraseResult
    data class WrongTag(val expectedUidHex: String, val actualUidHex: String?) : NfcEraseResult
    data object TagReadOnly : NfcEraseResult
    data object UnsupportedTag : NfcEraseResult
    data class EraseInterrupted(val message: String) : NfcEraseResult
}

/**
 * Schreibt [TagCharacter]-Daten als kompakten NDEF-Text-Record auf beschreibbare NFC-Tags
 * (`Ndef` und `NdefFormatable`).
 *
 * Alle Methoden führen Tag-I/O aus und müssen auf einem Hintergrund-Thread (z. B. in
 * `NfcAdapter.ReaderCallback`) aufgerufen werden – niemals auf dem UI-Thread.
 */
class NfcTagWriter(
    private val tagReader: NfcTagReader = NfcTagReader()
) {

    /**
     * Schreibt einen neu erstellten Charakter auf einen leeren, werksneuen (`NdefFormatable`)
     * oder bereits formatierten (`Ndef`) NFC-Tag.
     *
     * Ist [allowOverwrite] `false` und befindet sich bereits ein gültiger Charakter auf dem Tag,
     * bricht der Vorgang mit [NfcWriteResult.TagAlreadyHasCharacter] ab.
     */
    fun writeNewCharacter(
        tag: Tag,
        character: TagCharacter,
        allowOverwrite: Boolean
    ): NfcWriteResult {
        val actualUidHex = NfcTagReader.formatTagId(tag.id)
        val message = buildNdefMessage(character)

        val ndef = Ndef.get(tag)
        if (ndef != null) {
            if (!ndef.isWritable) {
                return NfcWriteResult.TagReadOnly
            }

            val requiredBytes = message.toByteArray().size
            if (ndef.maxSize > 0 && requiredBytes > ndef.maxSize) {
                return NfcWriteResult.InsufficientCapacity(
                    requiredBytes = requiredBytes,
                    maxBytes = ndef.maxSize
                )
            }

            return try {
                ndef.connect()

                if (!allowOverwrite) {
                    val existingMessage = ndef.ndefMessage
                    if (existingMessage != null) {
                        val existingTexts = tagReader.extractTextsFromMessage(existingMessage)
                        val existingResult = tagReader.decodeFirstCharacter(
                            ndefTexts = existingTexts,
                            tagUidHex = actualUidHex,
                            isWritable = true
                        )
                        if (existingResult is NfcReadResult.Success) {
                            return NfcWriteResult.TagAlreadyHasCharacter(existingResult.character)
                        }
                    }
                }

                ndef.writeNdefMessage(message)
                NfcWriteResult.Success(
                    character.copy(tagUidHex = actualUidHex, isWritable = true)
                )
            } catch (_: IOException) {
                NfcWriteResult.WriteInterrupted("Schreibvorgang unterbrochen – Tag bitte ruhig ans Gerät halten.")
            } catch (_: FormatException) {
                NfcWriteResult.WriteInterrupted("NFC-Tag konnte nicht beschrieben werden (Formatfehler).")
            } catch (_: SecurityException) {
                NfcWriteResult.WriteInterrupted("NFC-Schreibzugriff wurde unterbrochen.")
            } finally {
                try {
                    ndef.close()
                } catch (_: IOException) {
                    // Schließen darf keinen Absturz verursachen.
                }
            }
        }

        val formatable = NdefFormatable.get(tag) ?: return NfcWriteResult.UnsupportedTag
        return try {
            formatable.connect()
            formatable.format(message)
            NfcWriteResult.Success(
                character.copy(tagUidHex = actualUidHex, isWritable = true)
            )
        } catch (_: IOException) {
            NfcWriteResult.WriteInterrupted("Formatieren/Schreiben unterbrochen – Tag bitte ruhig halten.")
        } catch (_: FormatException) {
            NfcWriteResult.WriteInterrupted("Werkseitiger Tag konnte nicht als NDEF formatiert werden.")
        } catch (_: SecurityException) {
            NfcWriteResult.WriteInterrupted("NFC-Schreibzugriff wurde unterbrochen.")
        } finally {
            try {
                formatable.close()
            } catch (_: IOException) {
                // Schließen darf keinen Absturz verursachen.
            }
        }
    }

    /**
     * Aktualisiert den Highscore eines bestehenden Charakters auf dem passenden NFC-Tag.
     * Prüft fail-closed über [expectedTagUidHex], dass kein fremder Tag überschrieben wird.
     */
    fun updateHighscore(
        tag: Tag,
        character: TagCharacter,
        expectedTagUidHex: String?
    ): NfcWriteResult {
        val actualUidHex = NfcTagReader.formatTagId(tag.id)
        if (!isExpectedTagUid(expectedTagUidHex, actualUidHex)) {
            return NfcWriteResult.WrongTag(
                expectedUidHex = expectedTagUidHex.orEmpty(),
                actualUidHex = actualUidHex
            )
        }

        val ndef = Ndef.get(tag) ?: return NfcWriteResult.UnsupportedTag
        if (!ndef.isWritable) {
            return NfcWriteResult.TagReadOnly
        }

        val message = buildNdefMessage(character)
        val requiredBytes = message.toByteArray().size
        if (ndef.maxSize > 0 && requiredBytes > ndef.maxSize) {
            return NfcWriteResult.InsufficientCapacity(
                requiredBytes = requiredBytes,
                maxBytes = ndef.maxSize
            )
        }

        return try {
            ndef.connect()
            ndef.writeNdefMessage(message)
            NfcWriteResult.Success(
                character.copy(tagUidHex = actualUidHex, isWritable = true)
            )
        } catch (_: IOException) {
            NfcWriteResult.WriteInterrupted("Speichern unterbrochen – Tag bitte kurz ruhig halten.")
        } catch (_: FormatException) {
            NfcWriteResult.WriteInterrupted("NFC-Tag konnte nicht aktualisiert werden (Formatfehler).")
        } catch (_: SecurityException) {
            NfcWriteResult.WriteInterrupted("NFC-Schreibzugriff wurde unterbrochen.")
        } finally {
            try {
                ndef.close()
            } catch (_: IOException) {
                // Schließen darf keinen Absturz verursachen.
            }
        }
    }

    /**
     * Löscht gespeicherte Charakter-/NDEF-Daten auf einem beschreibbaren NFC-Tag,
     * indem eine leere NDEF-Nachricht (`TNF_EMPTY`) geschrieben wird.
     *
     * Ist [allowErase] `false`, werden vorhandene Daten zuerst gelesen und als
     * [NfcEraseResult.ConfirmRequired] zur Bestätigung zurückgegeben.
     */
    fun eraseTag(
        tag: Tag,
        expectedTagUidHex: String? = null,
        allowErase: Boolean
    ): NfcEraseResult {
        val actualUidHex = NfcTagReader.formatTagId(tag.id)
        if (allowErase && expectedTagUidHex != null && actualUidHex != expectedTagUidHex) {
            return NfcEraseResult.WrongTag(
                expectedUidHex = expectedTagUidHex,
                actualUidHex = actualUidHex
            )
        }

        val ndef = Ndef.get(tag)
        if (ndef == null) {
            return if (NdefFormatable.get(tag) != null) {
                NfcEraseResult.AlreadyBlank
            } else {
                NfcEraseResult.UnsupportedTag
            }
        }

        if (!ndef.isWritable) {
            return NfcEraseResult.TagReadOnly
        }

        return try {
            ndef.connect()
            val existingMessage = ndef.ndefMessage
            if (isMessageBlank(existingMessage)) {
                return NfcEraseResult.AlreadyBlank
            }

            if (!allowErase && existingMessage != null) {
                val existingTexts = tagReader.extractTextsFromMessage(existingMessage)
                val decoded = tagReader.decodeFirstCharacter(
                    ndefTexts = existingTexts,
                    tagUidHex = actualUidHex,
                    isWritable = true
                )
                return when (decoded) {
                    is NfcReadResult.Success -> NfcEraseResult.ConfirmRequired(
                        tagUidHex = actualUidHex,
                        existingCharacter = decoded.character,
                        hasUnknownData = false
                    )

                    else -> NfcEraseResult.ConfirmRequired(
                        tagUidHex = actualUidHex,
                        existingCharacter = null,
                        hasUnknownData = true
                    )
                }
            }

            ndef.writeNdefMessage(buildEmptyNdefMessage())
            NfcEraseResult.Success(tagUidHex = actualUidHex)
        } catch (_: IOException) {
            NfcEraseResult.EraseInterrupted("Löschvorgang unterbrochen – Tag bitte kurz ruhig halten.")
        } catch (_: FormatException) {
            NfcEraseResult.EraseInterrupted("NFC-Tag konnte nicht gelöscht werden (Formatfehler).")
        } catch (_: SecurityException) {
            NfcEraseResult.EraseInterrupted("NFC-Schreibzugriff wurde unterbrochen.")
        } finally {
            try {
                ndef.close()
            } catch (_: IOException) {
                // Schließen darf keinen Absturz verursachen.
            }
        }
    }

    internal fun isExpectedTagUid(expectedTagUidHex: String?, actualUidHex: String?): Boolean {
        return !expectedTagUidHex.isNullOrBlank() && actualUidHex == expectedTagUidHex
    }

    internal fun buildEmptyNdefMessage(): NdefMessage {
        return NdefMessage(
            arrayOf(
                NdefRecord(
                    NdefRecord.TNF_EMPTY,
                    ByteArray(0),
                    ByteArray(0),
                    ByteArray(0)
                )
            )
        )
    }

    internal fun isMessageBlank(message: NdefMessage?): Boolean {
        if (message == null || message.records.isEmpty()) return true
        return message.records.all { it.tnf == NdefRecord.TNF_EMPTY }
    }

    private fun buildNdefMessage(character: TagCharacter): NdefMessage {
        val payloadText = NfcTagCodec.encode(character)
        return NdefMessage(arrayOf(NdefRecord.createTextRecord("en", payloadText)))
    }
}
