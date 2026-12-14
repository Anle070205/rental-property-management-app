package com.example.rental_property_management_app.fragments

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.adapters.TenantInvoiceAdapter
import com.example.rental_property_management_app.databinding.FragmentTenantInvoiceBinding
import com.example.rental_property_management_app.models.TenantInvoice
import com.example.rental_property_management_app.models.TenantInvoiceStatus
import com.example.rental_property_management_app.utils.Constants
import com.example.rental_property_management_app.viewmodels.TenantInvoiceViewModel
import kotlinx.coroutines.launch

class TenantInvoiceFragment : Fragment(R.layout.fragment_tenant_invoice) {
    private var _binding: FragmentTenantInvoiceBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val viewModel: TenantInvoiceViewModel by viewModels()
    private lateinit var adapter: TenantInvoiceAdapter
    private var latestServerItems: List<TenantInvoice> = emptyList()
    private var lastError: String? = null
    private var isLoading = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentTenantInvoiceBinding.bind(view)
        val nav = findNavController()
        adapter = TenantInvoiceAdapter { nav.navigate(R.id.tenantInvoiceDetailFragment, bundleOf("invoiceId" to it)) }
        binding.items.layoutManager = LinearLayoutManager(requireContext())
        binding.items.adapter = adapter
        binding.toolbar.setNavigationOnClickListener { nav.navigateUp() }
        binding.sample.isVisible = Constants.USE_MOCK_TENANT_DATA
        binding.statusFilter.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.rc_invoice_all_status)) + resources.getStringArray(R.array.rc_invoice_status)
        )
        binding.etSearch.addTextChangedListener { renderFilteredList() }
        binding.filter.setOnClickListener { applyFilter() }
        binding.history.setOnClickListener { nav.navigate(R.id.paymentHistoryFragment) }
        binding.more.setOnClickListener { viewModel.more() }
        binding.retry.setOnClickListener { viewModel.refresh() }
        binding.swipe.setOnRefreshListener { viewModel.refresh() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.list.collect { state ->
                isLoading = state.loading
                latestServerItems = state.items
                lastError = state.error
                binding.swipe.isRefreshing = state.loading && state.items.isNotEmpty()
                binding.layoutLoading.isVisible = state.loading && state.items.isEmpty()
                binding.more.isVisible = !state.loading && state.nextPage != null
                renderFilteredList()
            }
        }
        viewModel.refresh()
    }

    private fun renderFilteredList() {
        val kw = binding.etSearch.text?.toString()?.trim().orEmpty().lowercase()
        val filtered = if (kw.isBlank()) {
            latestServerItems
        } else {
            val statusLabels = resources.getStringArray(R.array.rc_invoice_status)
            latestServerItems.filter { inv ->
                val statusLabel = statusLabels.getOrElse(inv.status.ordinal) { "" }
                inv.invoiceCode.lowercase().contains(kw) ||
                    inv.billingMonth.lowercase().contains(kw) ||
                    statusLabel.lowercase().contains(kw)
            }
        }
        adapter.submitList(filtered)
        binding.retry.isVisible = lastError != null
        binding.status.isVisible = !isLoading && (lastError != null || filtered.isEmpty())
        binding.status.text = lastError ?: getString(R.string.rc_invoice_empty)
    }

    private fun applyFilter() {
        val month = binding.month.text.toString().trim().ifBlank { null }
        if (month != null && !Regex("[0-9]{4}-(0[1-9]|1[0-2])").matches(month)) {
            binding.month.error = getString(R.string.rc_invoice_month_error)
            return
        }
        viewModel.filter(month, TenantInvoiceStatus.entries.getOrNull(binding.statusFilter.selectedItemPosition - 1))
    }

    override fun onDestroyView() {
        binding.items.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
