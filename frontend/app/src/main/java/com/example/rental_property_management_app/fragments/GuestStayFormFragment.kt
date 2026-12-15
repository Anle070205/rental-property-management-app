package com.example.rental_property_management_app.fragments

import android.Manifest
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.databinding.FragmentGuestStayFormBinding
import com.example.rental_property_management_app.models.CreateGuestStayRequest
import com.example.rental_property_management_app.utils.CccdBacKeyInput
import com.example.rental_property_management_app.utils.CccdNfcReader
import com.example.rental_property_management_app.utils.CccdQrParser
import com.example.rental_property_management_app.utils.ParsedCccdInfo
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.utils.ValidationUtils
import com.example.rental_property_management_app.viewmodels.GuestStayViewModel
import com.example.rental_property_management_app.viewmodels.MyRoomViewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class GuestStayFormFragment : Fragment(R.layout.fragment_guest_stay_form) {

    private var _binding: FragmentGuestStayFormBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val viewModel: GuestStayViewModel by viewModels()
    private val myRoomViewModel: MyRoomViewModel by viewModels()

    private var currentSideIsFront = true
    private var flashEnabled = false
    private var frontImageUrl: String? = null
    private var backImageUrl: String? = null
    private var qrVerified = false
    private var chipVerified = false
    private var selectedDobIso: String? = null
    private var nfcWaitDialog: AlertDialog? = null

    private val startCal: Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 18)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
    }
    private val endCal: Calendar = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 10)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
    }

    private val apiDateTimeFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
    private val displayDateTimeFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    private val compactDateTimeFormat = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

    private val scanQrLauncher = registerForActivityResult(ScanContract()) { result ->
        val raw = result.contents
        if (raw == null) {
            Toast.makeText(requireContext(), "Đã hủy quét QR CCCD", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        applyCccdPayload(raw)
    }

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri ?: return@registerForActivityResult
            if (currentSideIsFront) {
                frontImageUrl = uri.toString()
            } else {
                backImageUrl = uri.toString()
            }
            updateSideUi()
            Toast.makeText(
                requireContext(),
                if (currentSideIsFront) "Đã đính kèm ảnh mặt trước CCCD" else "Đã đính kèm ảnh mặt sau CCCD",
                Toast.LENGTH_SHORT
            ).show()
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                launchQrScanner()
            } else {
                Toast.makeText(
                    requireContext(),
                    "Chưa cấp quyền Camera. Bạn có thể chọn ảnh, dán chuỗi QR hoặc nhập thông tin thủ công.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentGuestStayFormBinding.bind(view)

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        updateDateTimeFields()
        updateSideUi()
        showStep(step = 1)

        binding.btnSideFront.setOnClickListener {
            currentSideIsFront = true
            updateSideUi()
        }
        binding.btnSideBack.setOnClickListener {
            currentSideIsFront = false
            updateSideUi()
        }
        binding.btnToggleFlash.setOnClickListener {
            flashEnabled = !flashEnabled
            binding.btnToggleFlash.text = if (flashEnabled) "Đèn flash: Bật" else "Đèn flash: Tắt"
        }

        binding.btnScanCccdCamera.setOnClickListener {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
            ) {
                launchQrScanner()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
        binding.btnPickCccdPhoto.setOnClickListener {
            showPhotoSourceDialog()
        }
        binding.btnPasteCccdQr.setOnClickListener { showPasteQrDialog() }
        binding.btnScanCccdNfc.setOnClickListener { handleScanCccdNfcClick() }
        binding.btnManualEntry.setOnClickListener { showStep(step = 2) }
        binding.btnNextStep2.setOnClickListener { showStep(step = 2) }
        binding.btnBackStep1.setOnClickListener { showStep(step = 1) }
        updateNfcHintUi()

        binding.tvStep1.setOnClickListener { showStep(step = 1) }
        binding.tvStep2.setOnClickListener { showStep(step = 2) }

        binding.btnChangeStayRange.setOnClickListener {
            pickDateTime(startCal) {
                updateDateTimeFields()
                pickDateTime(endCal) { updateDateTimeFields() }
            }
        }
        binding.etGuestDob.setOnClickListener { showDobPicker() }
        binding.etStayStart.setOnClickListener { pickDateTime(startCal) { updateDateTimeFields() } }
        binding.etStayEnd.setOnClickListener { pickDateTime(endCal) { updateDateTimeFields() } }
        binding.btnSubmitGuestStay.setOnClickListener { submitForm() }

        viewLifecycleOwner.lifecycleScope.launch {
            myRoomViewModel.room.collect { res ->
                val room = res.data
                if (room?.roomCode != null) {
                    binding.tvRoomContext.text = listOfNotNull(
                        "Phòng ${room.roomCode}",
                        room.address?.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.actionState.collect { res ->
                binding.progressSubmit.isVisible = res is Resource.Loading
                binding.btnSubmitGuestStay.isEnabled = res !is Resource.Loading
                when (res) {
                    is Resource.Success -> {
                        Toast.makeText(
                            requireContext(),
                            res.message ?: "Đã gửi khai báo khách lưu trú",
                            Toast.LENGTH_LONG
                        ).show()
                        viewModel.resetActionState()
                        findNavController().popBackStack()
                    }
                    is Resource.Error -> {
                        Toast.makeText(requireContext(), res.message, Toast.LENGTH_LONG).show()
                        viewModel.resetActionState()
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun showStep(step: Int) {
        val isStep1 = step == 1
        binding.layoutStep1.isVisible = isStep1
        binding.layoutStep2.isVisible = !isStep1

        val ctx = requireContext()
        if (isStep1) {
            binding.tvStep1.setBackgroundResource(R.drawable.rc_badge)
            binding.tvStep1.setTextColor(ContextCompat.getColor(ctx, R.color.rc_brand))
            binding.tvStep2.background = null
            binding.tvStep2.setTextColor(ContextCompat.getColor(ctx, R.color.rc_muted))
        } else {
            binding.tvStep1.setBackgroundResource(R.drawable.rc_badge_success)
            binding.tvStep1.setTextColor(ContextCompat.getColor(ctx, R.color.success))
            binding.tvStep2.setBackgroundResource(R.drawable.rc_badge)
            binding.tvStep2.setTextColor(ContextCompat.getColor(ctx, R.color.rc_brand))
        }
    }

    private fun updateSideUi() {
        val ctx = requireContext()
        if (currentSideIsFront) {
            binding.btnSideFront.setBackgroundResource(R.drawable.rc_badge)
            binding.btnSideFront.setTextColor(ContextCompat.getColor(ctx, R.color.rc_brand))
            binding.btnSideBack.setBackgroundResource(R.color.rc_camera_frame)
            binding.btnSideBack.setTextColor(ContextCompat.getColor(ctx, R.color.white))
            binding.btnPickCccdPhoto.text = "Ảnh mặt trước"
        } else {
            binding.btnSideFront.setBackgroundResource(R.color.rc_camera_frame)
            binding.btnSideFront.setTextColor(ContextCompat.getColor(ctx, R.color.white))
            binding.btnSideBack.setBackgroundResource(R.drawable.rc_badge)
            binding.btnSideBack.setTextColor(ContextCompat.getColor(ctx, R.color.rc_brand))
            binding.btnPickCccdPhoto.text = "Ảnh mặt sau"
        }

        val activeSource = if (currentSideIsFront) frontImageUrl else backImageUrl
        val uriPreview = activeSource?.takeIf { !it.startsWith("http") }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (uriPreview != null) {
            binding.ivActiveCccdPreview.isVisible = true
            binding.ivCameraPlaceholderIcon.isVisible = false
            binding.ivActiveCccdPreview.setImageURI(uriPreview)
            binding.tvCameraGuideHint.text =
                if (currentSideIsFront) "Đã chọn ảnh mặt trước CCCD" else "Đã chọn ảnh mặt sau CCCD"
        } else {
            binding.ivActiveCccdPreview.isVisible = false
            binding.ivCameraPlaceholderIcon.isVisible = true
            binding.tvCameraGuideHint.text = if (currentSideIsFront) {
                "Đặt MẶT TRƯỚC thẻ CCCD vào khung hình (hoặc chọn ảnh từ máy)"
            } else {
                "Đặt MẶT SAU thẻ CCCD có mã QR vào khung hình"
            }
        }

        val frontStatus = if (frontImageUrl != null) "Đã lưu" else "Chưa chụp"
        val backStatus = if (backImageUrl != null) "Đã lưu" else "Chưa chụp"
        binding.tvCaptureProgress.text = "Mặt trước: $frontStatus • Mặt sau: $backStatus"
    }

    private fun showPhotoSourceDialog() {
        val sideLabel = if (currentSideIsFront) "mặt trước" else "mặt sau"
        AlertDialog.Builder(requireContext())
            .setTitle("Chọn ảnh $sideLabel CCCD")
            .setItems(arrayOf("Chọn ảnh từ thư viện máy", "Nhập link URL ảnh (HTTP/HTTPS)")) { _, which ->
                if (which == 0) {
                    pickImageLauncher.launch("image/*")
                } else {
                    val input = EditText(requireContext()).apply {
                        hint = "https://..."
                        setPadding(36, 24, 36, 24)
                    }
                    AlertDialog.Builder(requireContext())
                        .setTitle("Nhập link ảnh $sideLabel CCCD")
                        .setView(input)
                        .setPositiveButton("Lưu") { _, _ ->
                            val url = input.text?.toString()?.trim().orEmpty()
                            if (Regex("https?://\\S+").matches(url)) {
                                if (currentSideIsFront) frontImageUrl = url else backImageUrl = url
                                updateSideUi()
                            } else {
                                Toast.makeText(requireContext(), getString(R.string.rc_incident_invalid_link), Toast.LENGTH_SHORT).show()
                            }
                        }
                        .setNegativeButton(getString(R.string.cancel), null)
                        .show()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun launchQrScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("Đưa mã QR trên thẻ CCCD gắn chip vào khung hình")
            setBeepEnabled(false)
            setOrientationLocked(true)
            setTorchEnabled(flashEnabled)
        }
        scanQrLauncher.launch(options)
    }

    private fun showPasteQrDialog() {
        val input = EditText(requireContext()).apply {
            hint = "VD: 079200001234||Lê Minh Khách|10051999|Nam|TP.HCM|01012022"
            minLines = 2
            setPadding(36, 24, 36, 24)
        }
        AlertDialog.Builder(requireContext())
            .setTitle("Nhập từ chuỗi QR CCCD")
            .setMessage("Dán chuỗi QR đọc từ thẻ CCCD để tự động điền biểu mẫu:")
            .setView(input)
            .setPositiveButton("Giải mã") { _, _ ->
                applyCccdPayload(input.text.toString())
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun applyCccdPayload(raw: String) {
        val parsed = CccdQrParser.parse(raw)
        if (parsed == null) {
            qrVerified = false
            binding.tvQrScanStatus.isVisible = true
            binding.tvQrScanStatus.setBackgroundResource(R.drawable.rc_badge_warning)
            binding.tvQrScanStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.warning))
            binding.tvQrScanStatus.text =
                "Mã QR không đúng định dạng CCCD gắn chip hỗ trợ. Vui lòng quét lại hoặc nhập thủ công."
            return
        }

        qrVerified = true
        binding.etGuestId.setText(parsed.identityNumber)
        binding.etGuestName.setText(parsed.fullName)
        selectedDobIso = parsed.dateOfBirthIso
        binding.etGuestDob.setText(parsed.dateOfBirthIso.orEmpty())
        binding.etGuestGender.setText(parsed.gender.orEmpty())
        parsed.address?.let { binding.etGuestAddress.setText(it) }

        binding.tvQrScanStatus.isVisible = true
        binding.tvQrScanStatus.setBackgroundResource(R.drawable.rc_badge_success)
        binding.tvQrScanStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.success))
        binding.tvQrScanStatus.text =
            "Đã trích xuất thông tin CCCD thành công! Đang chuyển sang Bước 2 để kiểm tra."

        showStep(step = 2)
    }

    private fun updateNfcHintUi() {
        binding.tvNfcInfoHint.text = when (CccdNfcReader.checkAvailability(requireContext())) {
            CccdNfcReader.NfcAvailability.AVAILABLE_ENABLED ->
                "Thiết bị có NFC: Nhấn nút trên để nhập khóa BAC (MRZ hoặc 9 số cuối CCCD + ngày sinh + hết hạn), sau đó áp thẻ vào mặt lưng."
            CccdNfcReader.NfcAvailability.AVAILABLE_DISABLED ->
                "Thiết bị có NFC nhưng đang tắt. Bật NFC trong Cài đặt hoặc dùng Quét QR CCCD / Nhập thủ công."
            CccdNfcReader.NfcAvailability.UNSUPPORTED ->
                "Thiết bị này (hoặc Emulator) không có chip NFC. Vui lòng dùng Quét QR CCCD, chọn ảnh hoặc Nhập thủ công."
        }
    }

    private fun handleScanCccdNfcClick() {
        when (CccdNfcReader.checkAvailability(requireContext())) {
            CccdNfcReader.NfcAvailability.UNSUPPORTED -> {
                AlertDialog.Builder(requireContext())
                    .setTitle("Thiết bị không hỗ trợ NFC")
                    .setMessage(
                        "Máy hiện tại (hoặc Android Emulator) không có phần cứng NFC để đọc chip CCCD trực tiếp.\n\n" +
                            "Bạn có thể quét mã QR trên thẻ CCCD, chọn ảnh mặt trước/sau hoặc nhập thông tin thủ công."
                    )
                    .setPositiveButton("Quét QR CCCD") { _, _ -> binding.btnScanCccdCamera.performClick() }
                    .setNeutralButton("Nhập thủ công") { _, _ -> showStep(step = 2) }
                    .setNegativeButton("Đóng", null)
                    .show()
            }
            CccdNfcReader.NfcAvailability.AVAILABLE_DISABLED -> {
                AlertDialog.Builder(requireContext())
                    .setTitle("NFC đang tắt")
                    .setMessage("Vui lòng bật NFC trong Cài đặt thiết bị để đọc chip CCCD, hoặc dùng phương án Quét QR / Nhập thủ công.")
                    .setPositiveButton("Mở Cài đặt NFC") { _, _ ->
                        runCatching { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
                    }
                    .setNeutralButton("Quét QR CCCD") { _, _ -> binding.btnScanCccdCamera.performClick() }
                    .setNegativeButton("Đóng", null)
                    .show()
            }
            CccdNfcReader.NfcAvailability.AVAILABLE_ENABLED -> showBacKeyInputDialog()
        }
    }

    private fun showBacKeyInputDialog() {
        val ctx = requireContext()
        val pad = (16 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }

        val guide = TextView(ctx).apply {
            text = "Để giải mã chip ICAO 9303, dán 3 dòng MRZ mặt sau CCCD HOẶC nhập 3 thông tin bên dưới (tự điền từ QR nếu đã quét):"
            textSize = 12f
        }
        container.addView(guide)

        val etMrz = EditText(ctx).apply {
            hint = "Dán MRZ mặt sau (tùy chọn, VD:\nIDVNM...\n990510...)"
            minLines = 3
            textSize = 12f
        }
        container.addView(etMrz)

        val etCccd = EditText(ctx).apply {
            hint = "Số CCCD (12 số hoặc 9 số cuối)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(binding.etGuestId.text?.toString()?.trim().orEmpty())
        }
        container.addView(etCccd)

        val etDob = EditText(ctx).apply {
            hint = "Ngày sinh (dd/MM/yyyy hoặc yyyy-MM-dd)"
            setText(selectedDobIso ?: binding.etGuestDob.text?.toString()?.trim().orEmpty())
        }
        container.addView(etDob)

        val etExpiry = EditText(ctx).apply {
            hint = "Ngày hết hạn CCCD (dd/MM/yyyy)"
        }
        container.addView(etExpiry)

        val scroll = ScrollView(ctx).apply { addView(container) }

        val dialog = AlertDialog.Builder(ctx)
            .setTitle("Khóa BAC đọc chip CCCD")
            .setView(scroll)
            .setPositiveButton("Bắt đầu quét NFC", null)
            .setNegativeButton(getString(R.string.cancel), null)
            .create()

        dialog.show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val mrzRaw = etMrz.text?.toString()?.trim().orEmpty()
            val bacKey = if (mrzRaw.isNotEmpty()) {
                CccdQrParser.parseMrz(mrzRaw) ?: run {
                    Toast.makeText(
                        ctx,
                        "Chuỗi MRZ chưa đúng chuẩn TD1 30 ký tự/dòng. Hãy kiểm tra lại hoặc nhập 3 ô bên dưới.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }
            } else {
                CccdQrParser.buildBacKeyInput(
                    cccdOrDoc9 = etCccd.text?.toString().orEmpty(),
                    dobInput = etDob.text?.toString().orEmpty(),
                    expiryInput = etExpiry.text?.toString().orEmpty()
                ) ?: run {
                    Toast.makeText(
                        ctx,
                        "Vui lòng nhập đủ Số CCCD (9 hoặc 12 số), Ngày sinh và Ngày hết hạn (dd/MM/yyyy).",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }
            }

            dialog.dismiss()
            startNfcScanning(bacKey)
        }
    }

    private fun startNfcScanning(bacKey: CccdBacKeyInput) {
        val ctx = requireContext()
        nfcWaitDialog?.dismiss()

        val waitDialog = AlertDialog.Builder(ctx)
            .setTitle("Đang chờ thẻ CCCD (NFC)")
            .setMessage("Áp sát mặt sau thẻ CCCD gắn chip vào mặt lưng điện thoại và giữ yên 2-3 giây...")
            .setCancelable(true)
            .setNegativeButton("Hủy") { _, _ ->
                CccdNfcReader.disableReaderMode(requireActivity())
            }
            .create()
        waitDialog.setOnDismissListener {
            CccdNfcReader.disableReaderMode(requireActivity())
        }
        nfcWaitDialog = waitDialog
        waitDialog.show()

        val enabled = CccdNfcReader.enableReaderMode(
            activity = requireActivity(),
            bacKeyInput = bacKey,
            scope = viewLifecycleOwner.lifecycleScope,
            onReading = {
                if (_binding != null && waitDialog.isShowing) {
                    waitDialog.setMessage("Đang xác thực BAC và đọc dữ liệu DG1 & DG13 từ chip... Vui lòng giữ nguyên thẻ.")
                }
            },
            onSuccess = { parsed ->
                waitDialog.dismiss()
                if (_binding != null) {
                    applyChipInfo(parsed)
                }
            },
            onError = { errorMsg ->
                if (_binding != null && waitDialog.isShowing) {
                    waitDialog.setMessage("$errorMsg\n\nBạn có thể giữ hoặc chạm lại thẻ để thử lại.")
                } else if (_binding != null) {
                    Toast.makeText(requireContext(), errorMsg, Toast.LENGTH_LONG).show()
                }
            }
        )

        if (!enabled) {
            waitDialog.dismiss()
            Toast.makeText(ctx, "Không thể bật chế độ đọc NFC trên thiết bị này.", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyChipInfo(parsed: ParsedCccdInfo) {
        chipVerified = true
        binding.etGuestId.setText(parsed.identityNumber)
        binding.etGuestName.setText(parsed.fullName)
        selectedDobIso = parsed.dateOfBirthIso ?: selectedDobIso
        binding.etGuestDob.setText((parsed.dateOfBirthIso ?: selectedDobIso).orEmpty())
        parsed.gender?.let { binding.etGuestGender.setText(it) }
        parsed.address?.let { binding.etGuestAddress.setText(it) }

        binding.tvChipVerifiedBadge.isVisible = true
        binding.tvQrScanStatus.isVisible = true
        binding.tvQrScanStatus.setBackgroundResource(R.drawable.rc_badge_success)
        binding.tvQrScanStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.success))
        binding.tvQrScanStatus.text =
            "Đã đọc & xác thực chip CCCD (NFC DG1/DG13) thành công! Đang chuyển sang Bước 2."

        showStep(step = 2)
    }

    private fun showDobPicker() {
        val cal = Calendar.getInstance()
        cal.set(1998, 0, 1)
        DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth ->
                val iso = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth)
                selectedDobIso = iso
                binding.etGuestDob.setText(iso)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun pickDateTime(target: Calendar, onUpdated: () -> Unit) {
        DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth ->
                TimePickerDialog(
                    requireContext(),
                    { _, hourOfDay, minute ->
                        target.set(year, month, dayOfMonth, hourOfDay, minute, 0)
                        onUpdated()
                    },
                    target.get(Calendar.HOUR_OF_DAY),
                    target.get(Calendar.MINUTE),
                    true
                ).show()
            },
            target.get(Calendar.YEAR),
            target.get(Calendar.MONTH),
            target.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun updateDateTimeFields() {
        binding.etStayStart.setText(displayDateTimeFormat.format(startCal.time))
        binding.etStayEnd.setText(displayDateTimeFormat.format(endCal.time))
        binding.tvStayRangeSummary.text =
            "Lưu trú: ${compactDateTimeFormat.format(startCal.time)} → ${compactDateTimeFormat.format(endCal.time)}"
    }

    private fun submitForm() {
        val name = binding.etGuestName.text?.toString()?.trim().orEmpty()
        val idNum = binding.etGuestId.text?.toString()?.trim().orEmpty()
        val gender = binding.etGuestGender.text?.toString()?.trim()?.ifEmpty { null }
        val guestAddress = binding.etGuestAddress.text?.toString()?.trim()?.ifEmpty { null }
        val phone = binding.etGuestPhone.text?.toString()?.trim()?.ifEmpty { null }
        val note = binding.etNote.text?.toString()?.trim()?.ifEmpty { null }

        var valid = true
        if (name.isBlank()) {
            binding.tilGuestName.error = "Vui lòng nhập họ và tên khách"
            valid = false
        } else {
            binding.tilGuestName.error = null
        }

        if (!Regex("^(\\d{9}|\\d{12})$").matches(idNum)) {
            binding.tilGuestId.error = "Số CCCD/CMND phải gồm 9 hoặc 12 chữ số"
            valid = false
        } else {
            binding.tilGuestId.error = null
        }

        if (phone != null && !ValidationUtils.isValidPhone(phone)) {
            binding.tilGuestPhone.error = "Số điện thoại Việt Nam không hợp lệ"
            valid = false
        } else {
            binding.tilGuestPhone.error = null
        }

        if (!endCal.time.after(startCal.time)) {
            binding.tilStayEnd.error = "Thời gian kết thúc phải sau thời gian bắt đầu"
            valid = false
        } else {
            binding.tilStayEnd.error = null
        }

        if (!binding.cbConsent.isChecked) {
            Toast.makeText(
                requireContext(),
                "Vui lòng xác nhận khách đồng ý cung cấp thông tin CCCD",
                Toast.LENGTH_SHORT
            ).show()
            valid = false
        }

        if (!valid) return

        val relation = when (binding.chipGroupRelation.checkedChipId) {
            R.id.chipRelative -> "RELATIVE"
            R.id.chipOther -> "OTHER"
            else -> "FRIEND"
        }

        val req = CreateGuestStayRequest(
            guestFullName = name,
            guestIdentityNumber = idNum,
            guestDateOfBirth = selectedDobIso,
            guestGender = gender,
            guestPhone = phone,
            relationship = relation,
            stayStartAt = apiDateTimeFormat.format(startCal.time),
            stayEndAt = apiDateTimeFormat.format(endCal.time),
            note = note,
            consentConfirmed = true,
            qrVerified = qrVerified,
            frontImageUrl = frontImageUrl,
            backImageUrl = backImageUrl,
            chipVerified = chipVerified,
            guestAddress = guestAddress
        )
        viewModel.createGuestStay(req)
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            updateNfcHintUi()
        }
    }

    override fun onPause() {
        activity?.let { CccdNfcReader.disableReaderMode(it) }
        super.onPause()
    }

    override fun onDestroyView() {
        nfcWaitDialog?.dismiss()
        nfcWaitDialog = null
        activity?.let { CccdNfcReader.disableReaderMode(it) }
        _binding = null
        super.onDestroyView()
    }
}
