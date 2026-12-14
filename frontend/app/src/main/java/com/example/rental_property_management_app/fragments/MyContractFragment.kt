package com.example.rental_property_management_app.fragments

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.databinding.FragmentMyContractBinding
import com.example.rental_property_management_app.models.MyContract
import com.example.rental_property_management_app.utils.Constants
import com.example.rental_property_management_app.utils.CurrencyUtils
import com.example.rental_property_management_app.utils.DateUtils
import com.example.rental_property_management_app.utils.PdfExportUtils
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.viewmodels.MyContractViewModel
import com.example.rental_property_management_app.viewmodels.canRequestRenewal
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class MyContractFragment : Fragment(R.layout.fragment_my_contract) {
    private var _binding: FragmentMyContractBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val viewModel: MyContractViewModel by viewModels()
    private var currentContract: MyContract? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentMyContractBinding.bind(view)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.retry.setOnClickListener { viewModel.load() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.contract.collect { result ->
                val contract = result.data
                binding.progress.isVisible = result is Resource.Loading
                binding.retry.isVisible = result is Resource.Error
                binding.status.text = result.message ?: getString(R.string.rc_no_contract)
                binding.status.isVisible = result is Resource.Error || (result is Resource.Success && contract?.id == null)
                binding.content.isVisible = contract?.id != null
                if (contract?.id != null) display(contract)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.renewalStatus.collect { result ->
                val renewal = (result as? Resource.Success)?.data
                binding.renewalStatus.isVisible = renewal != null
                if (renewal != null) {
                    val statusText = when (renewal.status) {
                        "PENDING" -> "Äang chá» chá»§ nhÃ  pháº£n há»“i"
                        "APPROVED" -> "ÄÃ£ Ä‘Æ°á»£c cháº¥p nháº­n â€¢ Há»£p Ä‘á»“ng má»›i Ä‘ang á»Ÿ tráº¡ng thÃ¡i nhÃ¡p"
                        "REJECTED" -> "Chá»§ nhÃ  Ä‘Ã£ tá»« chá»‘i"
                        else -> renewal.status
                    }
                    binding.renewalStatus.text = listOfNotNull(statusText, renewal.responseNote?.takeIf { it.isNotBlank() })
                        .joinToString("\nGhi chÃº: ")
                }
                binding.renew.isVisible = result is Resource.Success && canRequestRenewal(
                    viewModel.contract.value.data?.status,
                    viewModel.contract.value.data?.id,
                    renewal
                )
                binding.renew.isEnabled = result !is Resource.Loading && viewModel.renewalAction.value !is Resource.Loading
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.renewalAction.collect { result ->
                when (result) {
                    is Resource.Success -> {
                        Snackbar.make(view, "ÄÃ£ gá»­i yÃªu cáº§u gia háº¡n", Snackbar.LENGTH_SHORT).show()
                        viewModel.clearRenewalAction()
                    }
                    is Resource.Error -> {
                        Snackbar.make(view, result.message.orEmpty(), Snackbar.LENGTH_LONG).show()
                        viewModel.clearRenewalError()
                    }
                    is Resource.Loading, null -> Unit
                }
            }
        }
    }

    private fun display(contract: MyContract) {
        currentContract = contract
        binding.sample.isVisible = Constants.USE_MOCK_TENANT_DATA
        val status = when (contract.status) {
            "DRAFT" -> "Bản nháp"
            "SIGNED" -> "Đã ký (Chờ hiệu lực)"
            "ACTIVE" -> getString(R.string.rc_contract_active)
            "EXPIRED" -> getString(R.string.rc_contract_expired)
            "TERMINATED" -> getString(R.string.rc_contract_terminated)
            "PENDING" -> getString(R.string.rc_contract_pending)
            else -> contract.status.orEmpty()
        }
        binding.contractStatus.text = getString(R.string.rc_contract_status, status)
        val metaParts = listOfNotNull(
            contract.contractCode?.let { "Mã HĐ: $it" },
            contract.roomCode?.let { rc ->
                val prop = contract.propertyName?.let { " • $it" } ?: ""
                "Phòng $rc$prop"
            },
            contract.landlordName?.let { ln ->
                val phone = contract.landlordPhone?.let { " ($it)" } ?: ""
                "Chủ trọ: $ln$phone"
            }
        )
        binding.tvContractMeta.text = metaParts.joinToString("\n")
        binding.tvContractMeta.isVisible = metaParts.isNotEmpty()

        binding.startDate.text = getString(R.string.rc_contract_start, date(contract.startDate))
        binding.endDate.text = getString(R.string.rc_contract_end, date(contract.endDate))
        binding.rent.text = getString(R.string.rc_room_rent, contract.rentPrice?.let(CurrencyUtils::formatVND).orEmpty())
        binding.deposit.text = getString(R.string.rc_contract_deposit, contract.deposit?.let(CurrencyUtils::formatVND).orEmpty())

        val rateLines = listOfNotNull(
            contract.electricityUnitPrice?.let { "• Đơn giá điện: ${CurrencyUtils.formatVND(it)}/kWh" },
            contract.waterUnitPrice?.let {
                val mode = when (contract.waterBillingMode) {
                    "FIXED" -> "Khoán tháng"
                    "PER_PERSON" -> "Theo đầu người"
                    else -> "Theo m³"
                }
                "• Đơn giá nước ($mode): ${CurrencyUtils.formatVND(it)}"
            },
            contract.internetFee?.let { "• Internet: ${CurrencyUtils.formatVND(it)}" },
            contract.garbageFee?.let { "• Phí rác: ${CurrencyUtils.formatVND(it)}" },
            contract.serviceFee?.let { "• Dịch vụ chung: ${CurrencyUtils.formatVND(it)}" },
            contract.paymentDayOfMonth?.let { "• Hạn thanh toán hàng tháng: Ngày $it" }
        )
        binding.tvContractRates.isVisible = rateLines.isNotEmpty()
        binding.tvContractRates.text = rateLines.joinToString("\n")

        val hasRoommates = contract.roommates.isNotEmpty()
        binding.tvRoommatesHeader.isVisible = hasRoommates
        binding.tvContractRoommates.isVisible = hasRoommates
        if (hasRoommates) {
            binding.tvContractRoommates.text = contract.roommates.joinToString("\n") { rm ->
                val rel = rm.relationship?.let { " ($it)" } ?: ""
                val phone = rm.phone?.takeIf { it.isNotBlank() }?.let { " - $it" } ?: ""
                "• ${rm.fullName}$rel$phone"
            }
        }

        binding.terms.text = contract.terms
        binding.btnDownloadContractPdf.setOnClickListener { exportContractPdf(contract) }
        val renewalState = viewModel.renewalStatus.value
        binding.renew.isVisible = renewalState is Resource.Success && canRequestRenewal(
            contract.status, contract.id, renewalState.data
        )
        binding.renew.setOnClickListener {
            val id = contract.id ?: return@setOnClickListener
            MaterialAlertDialogBuilder(requireContext()).setMessage(R.string.rc_contract_confirm_renew)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.rc_contract_renew) { _, _ -> viewModel.requestRenewal(id) }
                .show()
        }
    }

    private fun exportContractPdf(contract: MyContract) {
        val lines = buildList {
            contract.contractCode?.let { add("Mã hợp đồng: $it") }
            add("Trạng thái: ${binding.contractStatus.text}")
            contract.roomCode?.let { rc ->
                add("Phòng: $rc${contract.propertyName?.let { " - $it" }.orEmpty()}")
            }
            contract.propertyAddress?.takeIf { it.isNotBlank() }?.let { add("Địa chỉ: $it") }
            contract.landlordName?.let { add("Chủ nhà trọ: $it (${contract.landlordPhone.orEmpty()})") }
            add("Ngày bắt đầu: ${date(contract.startDate)}")
            add("Ngày kết thúc: ${date(contract.endDate)}")
            add("Giá thuê hàng tháng: ${contract.rentPrice?.let(CurrencyUtils::formatVND).orEmpty()}")
            add("Tiền cọc: ${contract.deposit?.let(CurrencyUtils::formatVND).orEmpty()}")
            binding.tvContractRates.text?.toString()?.takeIf { it.isNotBlank() }?.let {
                add("Đơn giá dịch vụ:")
                addAll(it.lines())
            }
            if (contract.roommates.isNotEmpty()) {
                add("Người ở cùng:")
                contract.roommates.forEach { rm -> add("• ${rm.fullName} (${rm.relationship.orEmpty()})") }
            }
            add("Điều khoản hợp đồng:")
            add(contract.terms.orEmpty())
        }
        try {
            val code = contract.contractCode ?: "hop_dong_${contract.id ?: 0}"
            PdfExportUtils.exportTextDocumentPdf(
                context = requireContext(),
                fileName = "RoomCare_HopDong_$code.pdf",
                title = "HỢP ĐỒNG THUÊ PHÒNG TRỌ ROOMCARE",
                subtitle = "Mã hợp đồng: $code",
                lines = lines,
                chooserTitle = "Chia sẻ / Tải xuống hợp đồng PDF"
            )
            Snackbar.make(binding.root, getString(R.string.rc_export_success, "RoomCare_HopDong_$code.pdf"), Snackbar.LENGTH_LONG).show()
        } catch (e: Exception) {
            Snackbar.make(binding.root, "Không thể tạo file PDF: ${e.message}", Snackbar.LENGTH_LONG).show()
        }
    }

    private fun date(value: String?) = value?.let { DateUtils.parseApiDate(it)?.let(DateUtils::formatDate) ?: it }.orEmpty()

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
