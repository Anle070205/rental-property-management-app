package com.example.rental_property_management_app.fragments

import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.adapters.ContractRenewalRequestAdapter
import com.example.rental_property_management_app.databinding.FragmentRenewalRequestsBinding
import com.example.rental_property_management_app.models.ContractRenewalRequest
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.viewmodels.ContractViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class RenewalRequestsFragment : Fragment(R.layout.fragment_renewal_requests) {
    private var _binding: FragmentRenewalRequestsBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val viewModel: ContractViewModel by viewModels()
    private lateinit var adapter: ContractRenewalRequestAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentRenewalRequestsBinding.bind(view)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        adapter = ContractRenewalRequestAdapter(::confirmDecision)
        binding.rvRenewals.adapter = adapter
        binding.swipeRefresh.setOnRefreshListener { viewModel.loadRenewalRequests() }
        binding.btnRetry.setOnClickListener { viewModel.loadRenewalRequests() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.renewalRequestsState.collectLatest { state ->
                binding.swipeRefresh.isRefreshing = false
                binding.progress.isVisible = state is Resource.Loading
                binding.layoutError.isVisible = state is Resource.Error
                binding.tvEmpty.isVisible = state is Resource.Success && state.data.isNullOrEmpty()
                binding.rvRenewals.isVisible = state is Resource.Success && !state.data.isNullOrEmpty()
                if (state is Resource.Success) adapter.submitList(state.data.orEmpty())
                if (state is Resource.Error) binding.tvError.text = state.message.orEmpty()
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.renewalDecisionState.collectLatest { result ->
                when (result) {
                    is Resource.Success -> {
                        val request = result.data
                        val detail = request?.renewalContractCode?.let { " Đã tạo hợp đồng nháp $it." }.orEmpty()
                        Snackbar.make(binding.root, "Đã cập nhật yêu cầu.$detail", Snackbar.LENGTH_LONG).show()
                        viewModel.resetRenewalDecisionState()
                    }
                    is Resource.Error -> {
                        Snackbar.make(binding.root, result.message.orEmpty(), Snackbar.LENGTH_LONG).show()
                        viewModel.resetRenewalDecisionState()
                    }
                    else -> Unit
                }
            }
        }
        viewModel.loadRenewalRequests()
    }

    private fun confirmDecision(item: ContractRenewalRequest, status: String) {
        val input = EditText(requireContext()).apply {
            hint = "Ghi chú phản hồi (không bắt buộc)"
            maxLines = 3
        }
        val decision = if (status == "APPROVED") "chấp nhận" else "từ chối"
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("$decision yêu cầu gia hạn?")
            .setMessage("${item.tenantName} • ${item.contractCode} • Phòng ${item.roomCode}")
            .setView(input)
            .setNegativeButton("Hủy", null)
            .setPositiveButton(if (status == "APPROVED") "Chấp nhận" else "Từ chối") { _, _ ->
                viewModel.decideRenewalRequest(item.id, status, input.text?.toString()?.trim()?.ifBlank { null })
            }
            .show()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
