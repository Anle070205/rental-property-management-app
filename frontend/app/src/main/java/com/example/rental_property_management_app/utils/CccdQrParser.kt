package com.example.rental_property_management_app.utils

/**
 * Tiện ích giải mã thông tin CCCD gắn chip Việt Nam từ:
 * 1) Mã QR trên mặt trước/sau thẻ: SoCCCD|SoCMNDCu|HoTen|ddMMyyyy|GioiTinh|DiaChiThuongTru|NgayCap
 * 2) Dòng MRZ TD1 mặt sau thẻ (3 dòng x 30 ký tự) để tạo khóa BAC đọc chip NFC
 * 3) Dữ liệu giải mã từ EF.DG13 (ASN.1 BER-TLV) trong chip NFC ICAO 9303
 */
data class ParsedCccdInfo(
    val identityNumber: String,
    val fullName: String,
    val dateOfBirthIso: String?,
    val gender: String?,
    val address: String?,
    val expiryDateIso: String? = null,
    val chipVerified: Boolean = false
)

data class CccdBacKeyInput(
    val documentNumber9: String,
    val dateOfBirthYyMmDd: String,
    val dateOfExpiryYyMmDd: String
)

object CccdQrParser {

    fun parse(rawPayload: String?): ParsedCccdInfo? {
        val trimmed = rawPayload?.trim().orEmpty()
        if (trimmed.isEmpty() || !trimmed.contains('|')) {
            return null
        }

        val parts = trimmed.split('|').map { it.trim() }
        if (parts.size < 6) {
            return null
        }

        val cccd = parts[0].filter { it.isDigit() }
        if (cccd.length != 9 && cccd.length != 12) {
            return null
        }

        // Hỗ trợ cả định dạng 7 phần (có CMND cũ ở index 1) và 6 phần (Họ tên ở index 1)
        val hasOldIdSlot = parts.size >= 7
        val fullName = if (hasOldIdSlot) parts[2] else parts[1]
        if (fullName.isBlank()) {
            return null
        }

        val rawDob = if (hasOldIdSlot) parts[3] else parts[2]
        val gender = (if (hasOldIdSlot) parts[4] else parts[3]).takeIf { it.isNotBlank() }
        val address = (if (hasOldIdSlot) parts[5] else parts[4]).takeIf { it.isNotBlank() }

        return ParsedCccdInfo(
            identityNumber = cccd,
            fullName = fullName,
            dateOfBirthIso = normalizeDdMmYyyyToIso(rawDob),
            gender = gender,
            address = address,
            expiryDateIso = null,
            chipVerified = false
        )
    }

    /**
     * Tính chữ số kiểm tra theo chuẩn ICAO 9303 (trọng số 7, 3, 1 lặp lại).
     */
    fun computeMrzCheckDigit(input: String): Int {
        val weights = intArrayOf(7, 3, 1)
        var sum = 0
        for (i in input.indices) {
            val c = input[i]
            val value = when {
                c == '<' -> 0
                c in '0'..'9' -> c - '0'
                c in 'A'..'Z' -> c - 'A' + 10
                c in 'a'..'z' -> c - 'a' + 10
                else -> 0
            }
            sum += value * weights[i % 3]
        }
        return sum % 10
    }

    /**
     * Chuẩn hóa số CCCD (9 số cuối hoặc 12 số), ngày sinh và ngày hết hạn thành bộ khóa BAC (YYMMDD).
     */
    fun buildBacKeyInput(
        cccdOrDoc9: String,
        dobInput: String,
        expiryInput: String
    ): CccdBacKeyInput? {
        val digits = cccdOrDoc9.filter { it.isDigit() }
        val doc9 = when {
            digits.length == 12 -> digits.takeLast(9)
            digits.length == 9 -> digits
            else -> return null
        }
        val dobYyMmDd = normalizeDateToYyMmDd(dobInput) ?: return null
        val expiryYyMmDd = normalizeDateToYyMmDd(expiryInput) ?: return null
        return CccdBacKeyInput(
            documentNumber9 = doc9,
            dateOfBirthYyMmDd = dobYyMmDd,
            dateOfExpiryYyMmDd = expiryYyMmDd
        )
    }

    /**
     * Giải mã 3 dòng MRZ TD1 mặt sau thẻ CCCD Việt Nam (3 x 30 ký tự).
     * Dòng 1: IDVNM + 9 số cuối CCCD + checkDigit + ...
     * Dòng 2: YYMMDD(dob) + checkDigit + sex + YYMMDD(expiry) + checkDigit + nationality...
     */
    fun parseMrz(rawMrz: String?): CccdBacKeyInput? {
        val raw = rawMrz?.uppercase()?.trim().orEmpty()
        if (raw.isEmpty()) return null

        val lines = raw.lines()
            .map { it.replace("\\s+".toRegex(), "") }
            .filter { it.isNotBlank() }

        val (line1, line2) = when {
            lines.size >= 2 -> lines[0] to lines[1]
            else -> {
                val compact = raw.replace("\\s+".toRegex(), "")
                if (compact.length < 60) return null
                compact.substring(0, 30) to compact.substring(30, 60)
            }
        }

        if (line1.length < 15 || line2.length < 15) return null
        if (!line1.startsWith("ID") && !line1.startsWith("I<")) return null

        val doc9Raw = line1.substring(5, 14)
        val docCheck = line1[14]
        if (!doc9Raw.all { it.isDigit() }) return null
        if (docCheck in '0'..'9' && computeMrzCheckDigit(doc9Raw) != (docCheck - '0')) {
            return null
        }

        val dob = line2.substring(0, 6)
        val dobCheck = line2[6]
        if (!isValidYyMmDd(dob)) return null
        if (dobCheck in '0'..'9' && computeMrzCheckDigit(dob) != (dobCheck - '0')) {
            return null
        }

        val expiry = line2.substring(8, 14)
        val expiryCheck = line2[14]
        if (!isValidYyMmDd(expiry)) return null
        if (expiryCheck in '0'..'9' && computeMrzCheckDigit(expiry) != (expiryCheck - '0')) {
            return null
        }

        return CccdBacKeyInput(
            documentNumber9 = doc9Raw,
            dateOfBirthYyMmDd = dob,
            dateOfExpiryYyMmDd = expiry
        )
    }

    /**
     * Giải mã nhị phân EF.DG13 (ASN.1 BER-TLV) của thẻ CCCD gắn chip Việt Nam.
     * Cấu trúc chuẩn Bộ Công An: Wrapper 0x6D -> 0x30/0x31 -> các SEQUENCE chứa tag trường (0x02 0x01 <index>) + chuỗi UTF-8/Printable.
     */
    fun parseDg13Payload(rawBytes: ByteArray): ParsedCccdInfo? {
        if (rawBytes.size < 6) return null
        val fields = linkedMapOf<Int, String>()
        runCatching {
            val rootTlvs = readTlvs(rawBytes, 0, rawBytes.size)
            for (tlv in rootTlvs) {
                extractDg13FieldsRecursive(tlv, fields)
            }
        }.getOrElse { return null }

        val cccd = fields[1]?.filter { it.isDigit() }.orEmpty()
        val fullName = fields[2]?.trim().orEmpty()
        if ((cccd.length != 9 && cccd.length != 12) || fullName.isBlank()) {
            return null
        }

        val dobIso = fields[3]?.let { normalizeFlexibleDateToIso(it) }
        val gender = fields[4]?.trim()?.takeIf { it.isNotBlank() }
        // Trên CCCD gắn chip VN, trường 9 thường là nơi thường trú; dự phòng trường 8 nếu cần
        val address = (fields[9] ?: fields[8])?.trim()?.takeIf { it.isNotBlank() }
        val expiryIso = fields[12]?.let { normalizeFlexibleDateToIso(it) }

        return ParsedCccdInfo(
            identityNumber = cccd,
            fullName = fullName,
            dateOfBirthIso = dobIso,
            gender = gender,
            address = address,
            expiryDateIso = expiryIso,
            chipVerified = true
        )
    }

    private data class BerTlv(
        val tag: Int,
        val isConstructed: Boolean,
        val value: ByteArray
    )

    private fun extractDg13FieldsRecursive(tlv: BerTlv, out: MutableMap<Int, String>) {
        if (!tlv.isConstructed && tlv.tag != 0x6D) return
        val children = readTlvs(tlv.value, 0, tlv.value.size)

        // Kiểm tra SEQUENCE dạng [INTEGER fieldIndex, ... String value]
        if (tlv.tag == 0x30 && children.size >= 2 && children[0].tag == 0x02 && children[0].value.size in 1..2) {
            var fieldIndex = 0
            for (b in children[0].value) {
                fieldIndex = (fieldIndex shl 8) or (b.toInt() and 0xFF)
            }
            val stringNode = children.drop(1).firstOrNull { child ->
                child.tag == 0x0C || child.tag == 0x13 || child.tag == 0x16 || child.tag == 0x04
            }
            if (stringNode != null && fieldIndex > 0) {
                val decoded = stringNode.value.toString(Charsets.UTF_8).trim().trim('\u0000')
                if (decoded.isNotEmpty() && !out.containsKey(fieldIndex)) {
                    out[fieldIndex] = decoded
                }
                return
            }
        }

        for (child in children) {
            if (child.isConstructed || child.tag == 0x6D || child.tag == 0x30 || child.tag == 0x31) {
                extractDg13FieldsRecursive(child, out)
            }
        }
    }

    private fun readTlvs(data: ByteArray, start: Int, end: Int): List<BerTlv> {
        val result = mutableListOf<BerTlv>()
        var idx = start
        while (idx < end) {
            val firstByte = data[idx].toInt() and 0xFF
            if (firstByte == 0x00 || firstByte == 0xFF) {
                idx++
                continue
            }

            var tag = firstByte
            val constructed = (firstByte and 0x20) != 0
            idx++
            if ((firstByte and 0x1F) == 0x1F) {
                var guard = 0
                while (idx < end && guard < 4) {
                    val next = data[idx].toInt() and 0xFF
                    tag = (tag shl 8) or next
                    idx++
                    guard++
                    if ((next and 0x80) == 0) break
                }
            }

            if (idx >= end) break
            val lenByte = data[idx].toInt() and 0xFF
            idx++
            val length = if ((lenByte and 0x80) != 0) {
                val numLenBytes = lenByte and 0x7F
                if (numLenBytes == 0 || numLenBytes > 4 || idx + numLenBytes > end) break
                var len = 0
                repeat(numLenBytes) {
                    len = (len shl 8) or (data[idx].toInt() and 0xFF)
                    idx++
                }
                len
            } else {
                lenByte
            }

            if (length < 0 || idx + length > end) break
            val value = data.copyOfRange(idx, idx + length)
            result.add(BerTlv(tag = tag, isConstructed = constructed, value = value))
            idx += length
        }
        return result
    }

    fun normalizeDateToIso(raw: String?): String? = normalizeFlexibleDateToIso(raw.orEmpty())

    private fun normalizeFlexibleDateToIso(raw: String): String? {
        val trimmed = raw.trim()
        Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").matchEntire(trimmed)?.let { m ->
            val y = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            val d = m.groupValues[3].toIntOrNull() ?: return null
            if (y in 1900..2150 && mo in 1..12 && d in 1..31) {
                return "%04d-%02d-%02d".format(y, mo, d)
            }
            return null
        }
        Regex("^(\\d{2})[/\\-](\\d{2})[/\\-](\\d{4})$").matchEntire(trimmed)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            val y = m.groupValues[3].toIntOrNull() ?: return null
            if (y in 1900..2150 && mo in 1..12 && d in 1..31) {
                return "%04d-%02d-%02d".format(y, mo, d)
            }
            return null
        }
        return normalizeDdMmYyyyToIso(trimmed)
    }

    private fun normalizeDateToYyMmDd(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.length == 6 && isValidYyMmDd(trimmed)) {
            return trimmed
        }
        val iso = normalizeFlexibleDateToIso(trimmed) ?: return null
        // yyyy-MM-dd -> yyMMdd
        return iso.substring(2, 4) + iso.substring(5, 7) + iso.substring(8, 10)
    }

    private fun isValidYyMmDd(yyMmDd: String): Boolean {
        if (yyMmDd.length != 6 || !yyMmDd.all { it.isDigit() }) return false
        val mm = yyMmDd.substring(2, 4).toIntOrNull() ?: return false
        val dd = yyMmDd.substring(4, 6).toIntOrNull() ?: return false
        return mm in 1..12 && dd in 1..31
    }

    private fun normalizeDdMmYyyyToIso(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        if (digits.length != 8) {
            return null
        }
        val day = digits.substring(0, 2).toIntOrNull() ?: return null
        val month = digits.substring(2, 4).toIntOrNull() ?: return null
        val year = digits.substring(4, 8).toIntOrNull() ?: return null
        if (year < 1900 || year > 2150 || month !in 1..12 || day !in 1..31) {
            return null
        }
        return "%04d-%02d-%02d".format(year, month, day)
    }
}
