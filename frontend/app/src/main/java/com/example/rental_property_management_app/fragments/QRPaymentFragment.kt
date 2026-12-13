package com.example.rental_property_management_app.fragments

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.databinding.FragmentQrPaymentBinding
import com.example.rental_property_management_app.utils.CurrencyUtils
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.viewmodels.TenantInvoiceViewModel
import com.example.rental_property_management_app.viewmodels.TenantPaymentQr
import com.example.rental_property_management_app.viewmodels.TenantPaymentViewModel
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class QRPaymentFragment : Fragment(R.layout.fragment_qr_payment) {
    private var _binding: FragmentQrPaymentBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val viewModel: TenantPaymentViewModel by viewModels()
    private val invoiceViewModel: TenantInvoiceViewModel by viewModels()
    private val invoiceId get() = requireArguments().getLong("invoiceId")
    private var lastErrorFromProof = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentQrPaymentBinding.bind(view)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        binding.retry.setOnClickListener {
            if (lastErrorFromProof) {
                lastErrorFromProof = false
                invoiceViewModel.resetProofState()
                binding.layoutPaymentError.isVisible = false
                binding.scrollQrContent.isVisible = true
            } else {
                viewModel.loadQr(invoiceId)
            }
        }

        binding.btnConfirmTransfer.setOnClickListener {
            val note = binding.etTransferNote.text?.toString()?.trim().orEmpty()
            val url = binding.etProofUrl.text?.toString()?.trim()?.ifEmpty { null }
            if (note.isEmpty() && url == null) {
                binding.tilTransferNote.error = "Vui lòng nhập mã giao dịch hoặc link biên lai"
                return@setOnClickListener
            }
            if (url != null && !Regex("https?://\\S+").matches(url)) {
                binding.tilProofUrl.error = getString(R.string.rc_incident_invalid_link)
                return@setOnClickListener
            }
            binding.tilTransferNote.error = null
            binding.tilProofUrl.error = null
            invoiceViewModel.submitPaymentProof(invoiceId, note.ifEmpty { null }, url)
        }

        binding.btnSuccessViewInvoice.setOnClickListener {
            findNavController().navigate(R.id.tenantInvoiceDetailFragment, bundleOf("invoiceId" to invoiceId))
        }
        binding.btnSuccessDone.setOnClickListener {
            findNavController().navigateUp()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.qr.collect { result ->
                binding.progress.isVisible = result is Resource.Loading
                if (result is Resource.Error) {
                    lastErrorFromProof = false
                    binding.layoutPaymentError.isVisible = true
                    binding.layoutPaymentSuccess.isVisible = false
                    binding.scrollQrContent.isVisible = false
                    binding.error.text = result.message ?: "Không tải được thông tin thanh toán"
                } else if (result is Resource.Success) {
                    if (!binding.layoutPaymentSuccess.isVisible && !binding.layoutPaymentError.isVisible) {
                        binding.scrollQrContent.isVisible = true
                    }
                    result.data?.let(::display)
                } else {
                    binding.layoutPaymentError.isVisible = false
                    binding.layoutPaymentSuccess.isVisible = false
                    binding.scrollQrContent.isVisible = false
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            invoiceViewModel.proofState.collect { res ->
                when (res) {
                    is Resource.Loading -> {
                        binding.progress.isVisible = true
                        binding.btnConfirmTransfer.isEnabled = false
                    }
                    is Resource.Success -> {
                        binding.progress.isVisible = false
                        binding.btnConfirmTransfer.isEnabled = true
                        binding.scrollQrContent.isVisible = false
                        binding.layoutPaymentError.isVisible = false
                        binding.layoutPaymentSuccess.isVisible = true
                        val inv = res.data
                        binding.tvSuccessMessage.text = buildString {
                            if (inv != null) {
                                append("Đã gửi minh chứng cho hóa đơn ${inv.invoiceCode} (${CurrencyUtils.formatVND(inv.remainingAmount)}).\n")
                            }
                            append("Trạng thái hóa đơn vẫn chờ chủ nhà kiểm tra giao dịch và xác nhận thực thu.")
                        }
                        invoiceViewModel.resetProofState()
                    }
                    is Resource.Error -> {
                        binding.progress.isVisible = false
                        binding.btnConfirmTransfer.isEnabled = true
                        lastErrorFromProof = true
                        binding.scrollQrContent.isVisible = false
                        binding.layoutPaymentSuccess.isVisible = false
                        binding.layoutPaymentError.isVisible = true
                        binding.error.text = res.message ?: "Không gửi được minh chứng thanh toán"
                    }
                    null -> {
                        binding.btnConfirmTransfer.isEnabled = true
                    }
                }
            }
        }

        viewModel.loadQr(invoiceId)
    }

    private fun display(value: TenantPaymentQr) {
        val info = value.info
        binding.sample.isVisible = info.isSample
        binding.instructions.isVisible = !info.isSample
        binding.qr.isVisible = value.image != null
        binding.qr.setImageBitmap(value.image)
        binding.qrError.isVisible = value.image == null
        binding.bank.text = getString(R.string.rc_payment_bank, info.bankName)
        binding.account.text = getString(R.string.rc_payment_account, info.accountNumber)
        binding.amount.text = getString(R.string.rc_payment_amount, CurrencyUtils.formatVND(info.amount))
        binding.reference.text = getString(R.string.rc_payment_content, info.transferContent)
        if (binding.etTransferNote.text.isNullOrBlank()) {
            binding.etTransferNote.setText(info.transferContent)
        }
        binding.copyAccount.setOnClickListener { copy(R.string.rc_payment_copy_account, info.accountNumber) }
        binding.copyReference.setOnClickListener { copy(R.string.rc_payment_copy_content, info.transferContent) }
    }

    private fun copy(label: Int, value: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(label), value))
        Snackbar.make(binding.root, R.string.rc_payment_copied, Snackbar.LENGTH_SHORT).show()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
