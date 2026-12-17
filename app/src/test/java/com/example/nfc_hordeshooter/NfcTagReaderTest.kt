package com.example.nfc_hordeshooter

import com.example.nfc_hordeshooter.data.CharacterArchetype
import com.example.nfc_hordeshooter.data.TagCharacter
import com.example.nfc_hordeshooter.nfc.NfcReadResult
import com.example.nfc_hordeshooter.nfc.NfcTagCodec
import com.example.nfc_hordeshooter.nfc.NfcTagReader
import com.example.nfc_hordeshooter.nfc.NfcTagWriter
import com.example.nfc_hordeshooter.ui.state.TagDeleteState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NfcTagReaderTest {

    private val reader = NfcTagReader()

    @Test
    fun codec_encodeAndDecodeRoundTrip_preservesCharacterFields() {
        val original = TagCharacter(
            tagUidHex = "04A1B2C3",
            archetype = CharacterArchetype.CYBER_RANGER,
            name = "Blaze",
            highscore = 1280,
            isWritable = true
        )

        val encoded = NfcTagCodec.encode(original)
        assertEquals("v1|cyber_ranger|Blaze|1280", encoded)

        val decoded = NfcTagCodec.decode(encoded, tagUidHex = "04A1B2C3", isWritable = true)
        assertEquals(original, decoded)
    }

    @Test
    fun codec_encode_staysUnderNtag213PayloadLimit() {
        val maxLengthCharacter = TagCharacter(
            archetype = CharacterArchetype.IRON_VANGUARD,
            name = "A".repeat(NfcTagCodec.MAX_NAME_LENGTH),
            highscore = 999_999_999
        )

        val encodedBytes = NfcTagCodec.encode(maxLengthCharacter).toByteArray(Charsets.UTF_8)
        assertTrue(
            "Expected payload (${encodedBytes.size} bytes) < ${NfcTagCodec.MAX_PAYLOAD_BYTES}",
            encodedBytes.size < NfcTagCodec.MAX_PAYLOAD_BYTES
        )
    }

    @Test
    fun codec_decode_rejectsBlankAndInvalidPayloads() {
        assertNull(NfcTagCodec.decode(""))
        assertNull(NfcTagCodec.decode("   "))
        assertNull(NfcTagCodec.decode("v2|cyber_ranger|Blaze|100"))
        assertNull(NfcTagCodec.decode("v1|unknown_class|Blaze|100"))
        assertNull(NfcTagCodec.decode("v1|cyber_ranger|Blaze|-5"))
        assertNull(NfcTagCodec.decode("v1|cyber_ranger|Blaze|not_a_number"))
        assertNull(NfcTagCodec.decode("v1|cyber_ranger|Blaze"))
        assertNull(NfcTagCodec.decode("cyber_ranger"))
    }

    @Test
    fun codec_sanitizeName_stripsDelimiterControlCharsAndCapsLength() {
        val dirty = " \n\u0000Blaze|Admin\r\t" + "X".repeat(40)
        val sanitized = NfcTagCodec.sanitizeName(dirty)

        assertEquals(NfcTagCodec.MAX_NAME_LENGTH, sanitized.length)
        assertTrue(!sanitized.contains('|'))
        assertTrue(sanitized.startsWith("BlazeAdmin"))
    }

    @Test
    fun decodeFirstCharacter_distinguishesBlankInvalidAndSuccess() {
        val blank = reader.decodeFirstCharacter(
            ndefTexts = emptyList(),
            tagUidHex = "04A1B2C3",
            isWritable = true
        )
        assertTrue(blank is NfcReadResult.BlankOrUnconfiguredTag)

        val invalid = reader.decodeFirstCharacter(
            ndefTexts = listOf("random_unrecognized_text"),
            tagUidHex = "04A1B2C3",
            isWritable = true
        )
        assertTrue(invalid is NfcReadResult.InvalidData)

        val success = reader.decodeFirstCharacter(
            ndefTexts = listOf("v1|volt_striker|Nova|450"),
            tagUidHex = "04A1B2C3",
            isWritable = false
        )
        assertTrue(success is NfcReadResult.Success)
        val character = (success as NfcReadResult.Success).character
        assertEquals(CharacterArchetype.VOLT_STRIKER, character.archetype)
        assertEquals("Nova", character.name)
        assertEquals(450, character.highscore)
        assertEquals("04A1B2C3", character.tagUidHex)
        assertEquals(false, character.isWritable)
    }

    @Test
    fun parseRtdTextPayload_utf8AndUtf16_extractText() {
        val langUtf8 = "en".toByteArray(Charsets.US_ASCII)
        val textUtf8 = "v1|cyber_ranger|Blaze|0".toByteArray(Charsets.UTF_8)
        val payloadUtf8 = byteArrayOf(langUtf8.size.toByte()) + langUtf8 + textUtf8
        assertEquals("v1|cyber_ranger|Blaze|0", reader.parseRtdTextPayload(payloadUtf8))

        val langUtf16 = "de".toByteArray(Charsets.US_ASCII)
        val textUtf16 = "v1|iron_vanguard|Titan|50".toByteArray(Charsets.UTF_16)
        val statusByte = (0x80 or langUtf16.size).toByte()
        val payloadUtf16 = byteArrayOf(statusByte) + langUtf16 + textUtf16
        assertEquals("v1|iron_vanguard|Titan|50", reader.parseRtdTextPayload(payloadUtf16))
    }

    @Test
    fun parseRtdTextPayload_rejectsOversizedPayload() {
        val lang = "en".toByteArray(Charsets.US_ASCII)
        val hugeText = ByteArray(NfcTagReader.MAX_NDEF_PAYLOAD_BYTES + 10) { 'A'.code.toByte() }
        val payload = byteArrayOf(lang.size.toByte()) + lang + hugeText

        assertNull(reader.parseRtdTextPayload(payload))
    }

    @Test
    fun formatTagId_formatsValidUidAndRejectsEmptyOrOversized() {
        val uid = byteArrayOf(0x04, 0xA1.toByte(), 0xB2.toByte(), 0xC3.toByte())
        assertEquals("04A1B2C3", NfcTagReader.formatTagId(uid))
        assertNull(NfcTagReader.formatTagId(byteArrayOf()))
        assertNull(NfcTagReader.formatTagId(ByteArray(40)))
        assertNotNull(NfcTagReader.formatTagId(byteArrayOf(0x01)))
    }

    @Test
    fun writer_isMessageBlank_treatsNullAsBlankAndDeleteStateTracksConfirmation() {
        val writer = NfcTagWriter(reader)
        assertTrue(writer.isMessageBlank(null))

        val idle = TagDeleteState()
        assertTrue(!idle.awaitingConfirmation)

        val confirmingChar = TagDeleteState(
            pendingTagUidHex = "04A1B2C3",
            confirmCharacter = TagCharacter(
                tagUidHex = "04A1B2C3",
                archetype = CharacterArchetype.CYBER_RANGER,
                name = "Blaze",
                highscore = 500
            )
        )
        assertTrue(confirmingChar.awaitingConfirmation)

        val confirmingUnknown = TagDeleteState(confirmUnknownData = true)
        assertTrue(confirmingUnknown.awaitingConfirmation)
    }

    @Test
    fun writer_isExpectedTagUid_failsClosedOnNullOrMismatchedUid() {
        val writer = NfcTagWriter(reader)

        assertTrue(!writer.isExpectedTagUid(null, "04A1B2C3"))
        assertTrue(!writer.isExpectedTagUid("", "04A1B2C3"))
        assertTrue(!writer.isExpectedTagUid("04A1B2C3", null))
        assertTrue(!writer.isExpectedTagUid("04A1B2C3", "DEADBEEF"))
        assertTrue(writer.isExpectedTagUid("04A1B2C3", "04A1B2C3"))
        assertNull(reader.readIntent(null))
    }
}
