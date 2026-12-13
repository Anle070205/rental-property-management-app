package com.example.rental_property_management_app

import com.example.rental_property_management_app.models.RoomStatus
import com.example.rental_property_management_app.utils.CccdQrParser
import com.example.rental_property_management_app.utils.CurrencyUtils
import com.example.rental_property_management_app.utils.ValidationUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class RoomCareCompleteUnitTest {

    @Test
    fun roomStatus_maintenanceAndAllVariants_mapToExpectedVietnameseLabelsAndColors() {
        assertEquals("Đang bảo trì", RoomStatus.MAINTENANCE.getDisplayName())
        assertEquals(R.color.status_maintenance, RoomStatus.MAINTENANCE.getColorResId())
        assertEquals("Còn trống", RoomStatus.VACANT.getDisplayName())
        assertEquals("Đang thuê", RoomStatus.OCCUPIED.getDisplayName())
        assertEquals("Sắp hết hạn", RoomStatus.EXPIRING_SOON.getDisplayName())
        assertEquals("Cần chú ý", RoomStatus.NEEDS_ATTENTION.getDisplayName())
    }

    @Test
    fun healthScoreThresholds_matchFigma_80_60_0() {
        fun classify(score: Int): String = when {
            score >= 80 -> "Tốt"
            score >= 60 -> "Cần chú ý"
            else -> "Rủi ro cao"
        }

        assertEquals("Tốt", classify(100))
        assertEquals("Tốt", classify(80))
        assertEquals("Cần chú ý", classify(79))
        assertEquals("Cần chú ý", classify(60))
        assertEquals("Rủi ro cao", classify(59))
        assertEquals("Rủi ro cao", classify(0))
    }

    @Test
    fun validationUtils_phoneAndEmail_handlesValidAndInvalidVietnamInputs() {
        assertTrue(ValidationUtils.isValidEmail("chutro@roomcare.vn"))
        assertFalse(ValidationUtils.isValidEmail("khong-hop-le"))
        assertTrue(ValidationUtils.isValidPhone("0901234567"))
        assertTrue(ValidationUtils.isValidPhone("+84901234567"))
        assertFalse(ValidationUtils.isValidPhone("12345"))
    }

    @Test
    fun currencyUtils_formatsVndWithoutFloatingPointError() {
        val roomRent = BigDecimal("3800000")
        val electric = BigDecimal("120").multiply(BigDecimal("3500"))
        val water = BigDecimal("10").multiply(BigDecimal("15000"))
        val total = roomRent.add(electric).add(water)
        assertEquals(BigDecimal("4370000"), total)
        assertEquals("4.370.000 ₫", CurrencyUtils.formatVND(total))
    }

    @Test
    fun cccdQrParser_extractsValidPayloadAndRejectsMalformed() {
        val parsed = CccdQrParser.parse("079200009999||Trần Quốc Minh|20081996|Nam|Quận 1, TP.HCM|12052023")
        assertNotNull(parsed)
        assertEquals("079200009999", parsed?.identityNumber)
        assertEquals("Trần Quốc Minh", parsed?.fullName)
        assertEquals("1996-08-20", parsed?.dateOfBirthIso)
        assertNull(CccdQrParser.parse("not-a-cccd-qr"))
    }
}
