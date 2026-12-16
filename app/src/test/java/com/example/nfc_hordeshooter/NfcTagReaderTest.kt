package com.example.nfc_hordeshooter

import com.example.nfc_hordeshooter.nfc.CharacterIdSource
import com.example.nfc_hordeshooter.nfc.NfcTagReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NfcTagReaderTest {

    private val reader = NfcTagReader()

    @Test
    fun parseRtdTextPayload_utf8_extractsText() {
        val lang = "en".toByteArray(Charsets.US_ASCII)
        val text = "knight_01".toByteArray(Charsets.UTF_8)
        val payload = byteArrayOf(lang.size.toByte()) + lang + text

        val result = reader.parseRtdTextPayload(payload)

        assertEquals("knight_01", result)
    }

    @Test
    fun parseRtdTextPayload_utf16_extractsText() {
        val lang = "de".toByteArray(Charsets.US_ASCII)
        val text = "paladin_02".toByteArray(Charsets.UTF_16)
        val statusByte = (0x80 or lang.size).toByte()
        val payload = byteArrayOf(statusByte) + lang + text

        val result = reader.parseRtdTextPayload(payload)

        assertEquals("paladin_02", result)
    }

    @Test
    fun resolveCharacterId_prefersNdefTextOverTagId() {
        val tagId = byteArrayOf(0x04, 0xA1.toByte(), 0xB2.toByte(), 0xC3.toByte())

        val result = reader.resolveCharacterId(
            ndefTexts = listOf("characterId:cyber_ranger"),
            tagIdBytes = tagId
        )

        assertNotNull(result)
        assertEquals("cyber_ranger", result?.characterId)
        assertEquals(CharacterIdSource.NDEF_TEXT, result?.source)
        assertEquals("04A1B2C3", result?.tagUidHex)
    }

    @Test
    fun resolveCharacterId_fallsBackToTagIdWhenNoNdefText() {
        val tagId = byteArrayOf(0x04, 0x1F, 0x8A.toByte(), 0x09)

        val result = reader.resolveCharacterId(
            ndefTexts = listOf("   "),
            tagIdBytes = tagId
        )

        assertNotNull(result)
        assertEquals("TAG-041F8A09", result?.characterId)
        assertEquals(CharacterIdSource.TAG_ID, result?.source)
        assertEquals("041F8A09", result?.tagUidHex)
    }

    @Test
    fun resolveCharacterId_returnsNullWhenNoDataAvailable() {
        val result = reader.resolveCharacterId(
            ndefTexts = emptyList(),
            tagIdBytes = byteArrayOf()
        )

        assertNull(result)
    }

    @Test
    fun parseRtdTextPayload_rejectsOversizedPayload() {
        val lang = "en".toByteArray(Charsets.US_ASCII)
        val hugeText = ByteArray(NfcTagReader.MAX_NDEF_PAYLOAD_BYTES + 10) { 'A'.code.toByte() }
        val payload = byteArrayOf(lang.size.toByte()) + lang + hugeText

        assertNull(reader.parseRtdTextPayload(payload))
    }

    @Test
    fun normalizeCharacterIdFromText_stripsControlCharsAndCapsLength() {
        val raw = "characterId:\n\u0000" + "x".repeat(120) + "\r\t"

        val normalized = reader.normalizeCharacterIdFromText(raw)

        assertNotNull(normalized)
        assertEquals(NfcTagReader.MAX_CHARACTER_ID_LENGTH, normalized?.length)
        assertEquals("x".repeat(NfcTagReader.MAX_CHARACTER_ID_LENGTH), normalized)
    }
}
