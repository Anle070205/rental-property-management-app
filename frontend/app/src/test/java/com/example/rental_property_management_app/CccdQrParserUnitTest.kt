package com.example.rental_property_management_app

import com.example.rental_property_management_app.utils.CccdQrParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class CccdQrParserUnitTest {

    @Test
    fun parseSevenFieldCccdQr_extractsVerifiedFields() {
        val raw = "079200001234|025123456|Lê Minh Khách|10051999|Nam|123 Lê Lợi, Q1, TP.HCM|01012022"
        val parsed = CccdQrParser.parse(raw)
        assertNotNull(parsed)
        assertEquals("079200001234", parsed!!.identityNumber)
        assertEquals("Lê Minh Khách", parsed.fullName)
        assertEquals("1999-05-10", parsed.dateOfBirthIso)
        assertEquals("Nam", parsed.gender)
    }

    @Test
    fun parseSixFieldCccdQr_extractsVerifiedFields() {
        val raw = "079200005678|Nguyễn Thị Thân|01011975|Nữ|Hà Nội|15062021"
        val parsed = CccdQrParser.parse(raw)
        assertNotNull(parsed)
        assertEquals("079200005678", parsed!!.identityNumber)
        assertEquals("Nguyễn Thị Thân", parsed.fullName)
        assertEquals("1975-01-01", parsed.dateOfBirthIso)
        assertEquals("Nữ", parsed.gender)
    }

    @Test
    fun parseInvalidOrIncompleteQr_returnsNullWithoutFabricating() {
        assertNull(CccdQrParser.parse(null))
        assertNull(CccdQrParser.parse("invalid-qr-payload"))
        assertNull(CccdQrParser.parse("12345||Short ID|10051999|Nam|HCM|01012022"))
        assertNull(CccdQrParser.parse("079200001234|||10051999|Nam|HCM|01012022"))
    }

    @Test
    fun buildBacKeyInput_extracts9DigitsAndDates() {
        val bac = CccdQrParser.buildBacKeyInput("079200001234", "10/05/1999", "2029-05-10")
        assertNotNull(bac)
        assertEquals("200001234", bac!!.documentNumber9)
        assertEquals("990510", bac.dateOfBirthYyMmDd)
        assertEquals("290510", bac.dateOfExpiryYyMmDd)

        assertNull(CccdQrParser.buildBacKeyInput("12345", "10/05/1999", "2029-05-10"))
        assertNull(CccdQrParser.buildBacKeyInput("079200001234", "99/99/1999", "2029-05-10"))
    }

    @Test
    fun parseMrzTd1_validatesCheckDigitsAndExtractsBacKey() {
        val doc9 = "200001234"
        val dob = "990510"
        val exp = "290510"
        val d1 = CccdQrParser.computeMrzCheckDigit(doc9)
        val d2 = CccdQrParser.computeMrzCheckDigit(dob)
        val d3 = CccdQrParser.computeMrzCheckDigit(exp)

        val line1 = "IDVNM$doc9$d1" + "079200001234<<<"
        val line2 = "$dob${d2}M$exp${d3}VNM<<<<<<<<<<<0"
        val line3 = "LE<<MINH<KHACH<<<<<<<<<<<<<<<<"

        val parsed = CccdQrParser.parseMrz("$line1\n$line2\n$line3")
        assertNotNull(parsed)
        assertEquals(doc9, parsed!!.documentNumber9)
        assertEquals(dob, parsed.dateOfBirthYyMmDd)
        assertEquals(exp, parsed.dateOfExpiryYyMmDd)

        // Check digit sai -> reject
        val badLine2 = "${dob}9M$exp${d3}VNM<<<<<<<<<<<0"
        assertNull(CccdQrParser.parseMrz("$line1\n$badLine2\n$line3"))
    }

    @Test
    fun parseDg13Payload_decodesUtf8VietnameseAndMarksChipVerified() {
        val dg13Bytes = buildSampleDg13(
            mapOf(
                1 to "079200001234",
                2 to "Lê Minh Khách",
                3 to "10/05/1999",
                4 to "Nam",
                9 to "123 Lê Lợi, Bến Nghé, Quận 1, TP.HCM",
                12 to "10/05/2029"
            )
        )
        val parsed = CccdQrParser.parseDg13Payload(dg13Bytes)
        assertNotNull(parsed)
        assertTrue(parsed!!.chipVerified)
        assertEquals("079200001234", parsed.identityNumber)
        assertEquals("Lê Minh Khách", parsed.fullName)
        assertEquals("1999-05-10", parsed.dateOfBirthIso)
        assertEquals("Nam", parsed.gender)
        assertEquals("123 Lê Lợi, Bến Nghé, Quận 1, TP.HCM", parsed.address)
        assertEquals("2029-05-10", parsed.expiryDateIso)

        assertNull(CccdQrParser.parseDg13Payload(byteArrayOf(0x6D, 0x05, 0x30)))
    }

    private fun buildSampleDg13(fields: Map<Int, String>): ByteArray {
        val entries = ByteArrayOutputStream()
        for ((idx, value) in fields) {
            val valBytes = value.toByteArray(Charsets.UTF_8)
            val strTlv = tlv(0x0C, valBytes)
            val intTlv = tlv(0x02, byteArrayOf(idx.toByte()))
            val seq = ByteArrayOutputStream().apply {
                write(intTlv)
                write(strTlv)
            }.toByteArray()
            entries.write(tlv(0x30, seq))
        }
        val setWrap = tlv(0x31, entries.toByteArray())
        return tlv(0x6D, setWrap)
    }

    private fun tlv(tag: Int, value: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = value.size
        if (len < 0x80) {
            out.write(len)
        } else {
            out.write(0x81)
            out.write(len)
        }
        out.write(value)
        return out.toByteArray()
    }
}
