package com.example.rental_property_management_app.utils

import android.app.Activity
import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.IsoDep
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.sf.scuba.smartcards.IsoDepCardService
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.jmrtd.BACKey
import org.jmrtd.PassportService
import org.jmrtd.lds.icao.DG1File
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.Security

/**
 * Bộ đọc chip CCCD gắn chip Việt Nam chuẩn ICAO 9303 (BAC -> EF.DG1 & EF.DG13) qua NFC IsoDep.
 */
object CccdNfcReader {

    enum class NfcAvailability {
        AVAILABLE_ENABLED,
        AVAILABLE_DISABLED,
        UNSUPPORTED
    }

    @Volatile
    private var bcRegistered = false

    private fun ensureBouncyCastle() {
        if (!bcRegistered) {
            synchronized(this) {
                if (!bcRegistered) {
                    Security.removeProvider("BC")
                    Security.insertProviderAt(BouncyCastleProvider(), 1)
                    bcRegistered = true
                }
            }
        }
    }

    fun checkAvailability(context: Context): NfcAvailability {
        val adapter = NfcAdapter.getDefaultAdapter(context) ?: return NfcAvailability.UNSUPPORTED
        return if (adapter.isEnabled) {
            NfcAvailability.AVAILABLE_ENABLED
        } else {
            NfcAvailability.AVAILABLE_DISABLED
        }
    }

    fun enableReaderMode(
        activity: Activity,
        bacKeyInput: CccdBacKeyInput,
        scope: CoroutineScope,
        onReading: () -> Unit,
        onSuccess: (ParsedCccdInfo) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        val adapter = NfcAdapter.getDefaultAdapter(activity) ?: return false
        if (!adapter.isEnabled) return false

        val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        val extras = Bundle().apply {
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250)
        }

        adapter.enableReaderMode(
            activity,
            { tag: Tag? ->
                if (tag == null) return@enableReaderMode
                scope.launch {
                    onReading()
                    val result = withContext(Dispatchers.IO) {
                        runCatching { readTag(tag, bacKeyInput) }
                    }
                    result.onSuccess { info ->
                        onSuccess(info)
                    }.onFailure { err ->
                        onError(mapFriendlyError(err))
                    }
                }
            },
            flags,
            extras
        )
        return true
    }

    fun disableReaderMode(activity: Activity) {
        runCatching {
            NfcAdapter.getDefaultAdapter(activity)?.disableReaderMode(activity)
        }
    }

    fun readTag(tag: Tag, bacKeyInput: CccdBacKeyInput): ParsedCccdInfo {
        ensureBouncyCastle()
        val isoDep = IsoDep.get(tag)
            ?: throw IllegalStateException("Thẻ vừa chạm không hỗ trợ chuẩn ISO-DEP (CCCD gắn chip).")

        var cardService: IsoDepCardService? = null
        var passportService: PassportService? = null
        try {
            isoDep.timeout = 10_000
            cardService = IsoDepCardService(isoDep)
            cardService.open()

            passportService = PassportService(
                cardService,
                256,
                PassportService.DEFAULT_MAX_BLOCKSIZE,
                false,
                false
            )
            passportService.open()
            passportService.sendSelectApplet(false)

            val bacKey = BACKey(
                bacKeyInput.documentNumber9,
                bacKeyInput.dateOfBirthYyMmDd,
                bacKeyInput.dateOfExpiryYyMmDd
            )
            passportService.doBAC(bacKey)

            var dg1Name: String? = null
            var dg1DobIso: String? = null
            var dg1Gender: String? = null
            var dg1ExpiryIso: String? = null
            var dg1DocNumber: String? = null

            runCatching {
                passportService.getInputStream(PassportService.EF_DG1, PassportService.DEFAULT_MAX_BLOCKSIZE).use { dg1In ->
                    val dg1Bytes = dg1In.readBytes()
                    val dg1 = DG1File(ByteArrayInputStream(dg1Bytes))
                    val mrz = dg1.mrzInfo
                    val surname = mrz.primaryIdentifier?.replace('<', ' ')?.trim().orEmpty()
                    val given = mrz.secondaryIdentifier?.replace('<', ' ')?.trim().orEmpty()
                    dg1Name = listOf(surname, given).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null }
                    dg1DocNumber = mrz.optionalData1?.filter { it.isDigit() }?.takeIf { it.length == 12 }
                        ?: mrz.documentNumber?.filter { it.isDigit() }?.takeIf { it.isNotBlank() }
                    dg1DobIso = parseMrzYyMmDdToIso(mrz.dateOfBirth, isExpiry = false)
                    dg1ExpiryIso = parseMrzYyMmDdToIso(mrz.dateOfExpiry, isExpiry = true)
                    dg1Gender = when (mrz.gender?.toString()?.uppercase()) {
                        "MALE", "M" -> "Nam"
                        "FEMALE", "F" -> "Nữ"
                        else -> null
                    }
                }
            }

            val dg13Parsed = runCatching {
                passportService.getInputStream(PassportService.EF_DG13, PassportService.DEFAULT_MAX_BLOCKSIZE).use { dg13In ->
                    CccdQrParser.parseDg13Payload(dg13In.readBytes())
                }
            }.getOrNull()

            val resolvedId = dg13Parsed?.identityNumber ?: dg1DocNumber ?: bacKeyInput.documentNumber9
            val resolvedName = dg13Parsed?.fullName ?: dg1Name.orEmpty()
            if (resolvedId.isBlank() || resolvedName.isBlank()) {
                throw IllegalStateException("Không đọc được họ tên hoặc số CCCD từ chip thẻ.")
            }

            return ParsedCccdInfo(
                identityNumber = resolvedId,
                fullName = resolvedName,
                dateOfBirthIso = dg13Parsed?.dateOfBirthIso ?: dg1DobIso,
                gender = dg13Parsed?.gender ?: dg1Gender,
                address = dg13Parsed?.address,
                expiryDateIso = dg13Parsed?.expiryDateIso ?: dg1ExpiryIso,
                chipVerified = true
            )
        } finally {
            runCatching { passportService?.close() }
            runCatching { cardService?.close() }
            runCatching { if (isoDep.isConnected) isoDep.close() }
        }
    }

    private fun parseMrzYyMmDdToIso(yyMmDd: String?, isExpiry: Boolean): String? {
        val clean = yyMmDd?.filter { it.isDigit() }.orEmpty()
        if (clean.length != 6) return null
        val yy = clean.substring(0, 2).toIntOrNull() ?: return null
        val mm = clean.substring(2, 4).toIntOrNull() ?: return null
        val dd = clean.substring(4, 6).toIntOrNull() ?: return null
        if (mm !in 1..12 || dd !in 1..31) return null
        val fullYear = if (isExpiry) {
            2000 + yy
        } else {
            val currentYy = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) % 100
            if (yy <= currentYy) 2000 + yy else 1900 + yy
        }
        return "%04d-%02d-%02d".format(fullYear, mm, dd)
    }

    private fun mapFriendlyError(err: Throwable): String {
        val msg = err.message.orEmpty()
        return when {
            err is TagLostException || msg.contains("Tag was lost", ignoreCase = true) ->
                "Thẻ CCCD bị nhấc ra quá nhanh. Vui lòng giữ áp sát thẻ vào mặt lưng điện thoại 2-3 giây."
            msg.contains("6300", ignoreCase = true) ||
                msg.contains("6982", ignoreCase = true) ||
                msg.contains("BAC", ignoreCase = true) ||
                msg.contains("Security", ignoreCase = true) ->
                "Xác thực khóa BAC thất bại. Hãy kiểm tra lại 9 số cuối CCCD, ngày sinh và ngày hết hạn (hoặc dòng MRZ)."
            err is IOException ->
                "Mất kết nối NFC với chip CCCD. Vui lòng đặt lại thẻ cố định trên vùng ăng-ten NFC."
            err is IllegalStateException && msg.isNotBlank() -> msg
            else -> "Không thể đọc chip CCCD (${err.javaClass.simpleName}). Vui lòng thử lại hoặc dùng Quét QR / Nhập thủ công."
        }
    }
}
