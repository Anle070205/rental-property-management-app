package com.example.rental_property_management_app.fragments

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.adapters.DebtAdapter
import com.example.rental_property_management_app.databinding.FragmentDebtBinding
import com.example.rental_property_management_app.models.DebtSummaryResponse
import com.example.rental_property_management_app.models.RoomResponse
import com.example.rental_property_management_app.models.RoomTenantDebtResponse
import com.example.rental_property_management_app.utils.CurrencyUtils
import com.example.rental_property_management_app.utils.PdfExportUtils
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.viewmodels.DebtViewModel
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class DebtFragment : Fragment() {

    private var _binding: FragmentDebtBinding? = null
    private val binding get() = _binding!!

    private val viewModel: DebtViewModel by viewModels()
    private lateinit var adapter: DebtAdapter
    private var currentDebtItems: List<RoomTenantDebtResponse> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDebtBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbar()
        setupRecyclerView()
        setupFilters()
        observeStates()

        viewModel.loadRooms()
        viewModel.loadDebts()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }
        binding.btnExportReport.setOnClickListener {
            viewModel.exportDebtReport()
        }
    }

    private fun setupRecyclerView() {
        adapter = DebtAdapter(
            onViewInvoiceClick = { debtItem -> openInvoicePickerOrDetail(debtItem) },
            onViewHistoryClick = { debtItem -> showDebtHistory(debtItem) },
            onContactClick = { debtItem -> showContactOptions(debtItem) },
            onRemindClick = { debtItem -> showSingleRemindDialog(debtItem) }
        )
        binding.rvDebts.adapter = adapter
    }

    private fun setupFilters() {
        binding.etSearch.addTextChangedListener { editable ->
            val kw = editable?.toString()?.trim()
            if (kw != viewModel.currentKeyword) {
                viewModel.loadDebts(keyword = kw)
            }
        }

        binding.btnMonthFilter.setOnClickListener {
            showMonthPicker()
        }

        binding.chipGroupOverdue.setOnCheckedStateChangeListener { _, checkedIds ->
            val level = when (checkedIds.firstOrNull()) {
                R.id.chipNotDue -> "NOT_DUE"
                R.id.chipOverdue1To7 -> "OVERDUE_1_7"
                R.id.chipOverdue8To30 -> "OVERDUE_8_30"
                R.id.chipOverdue30Plus -> "OVERDUE_30_PLUS"
                else -> null
            }
            viewModel.loadDebts(overdueLevel = level)
        }

        binding.btnBulkRemind.setOnClickListener {
            showBulkRemindDialog()
        }

        binding.swipeRefresh.setOnRefreshListener {
            viewModel.loadDebts()
        }

        binding.btnRetry.setOnClickListener {
            viewModel.loadDebts()
        }
    }

    private fun observeStates() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.roomsState.collectLatest { rooms ->
                setupRoomSpinner(rooms)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.debtsState.collectLatest { resource ->
                when (resource) {
                    is Resource.Loading -> showLoading()
                    is Resource.Success -> {
                        binding.swipeRefresh.isRefreshing = false
                        hideAllStates()
                        val summary = resource.data
                        if (summary != null) {
                            bindSummary(summary)
                        }
                    }
                    is Resource.Error -> {
                        binding.swipeRefresh.isRefreshing = false
                        hideAllStates()
                        binding.layoutError.visibility = View.VISIBLE
                        binding.scrollContent.visibility = View.GONE
                        binding.tvError.text = resource.message ?: getString(R.string.error_loading)
                    }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.tenantDebtDetailState.collectLatest { resource ->
                resource ?: return@collectLatest
                when (resource) {
                    is Resource.Loading -> Unit
                    is Resource.Success -> {
                        val detail = resource.data
                        if (detail != null) {
                            presentHistoryDialog(detail)
                        }
                        viewModel.resetTenantDebtDetailState()
                    }
                    is Resource.Error -> {
                        Snackbar.make(binding.root, resource.message ?: "Không tải được lịch sử công nợ", Snackbar.LENGTH_SHORT).show()
                        viewModel.resetTenantDebtDetailState()
                    }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.remindState.collectLatest { resource ->
                resource ?: return@collectLatest
                when (resource) {
                    is Resource.Loading -> {
                        binding.btnBulkRemind.isEnabled = false
                    }
                    is Resource.Success -> {
                        binding.btnBulkRemind.isEnabled = true
                        val data = resource.data
                        val msg = data?.message
                            ?: "Đã gửi nhắc nợ đến ${data?.notifiedCount ?: 0} khách thuê"
                        Snackbar.make(binding.root, msg, Snackbar.LENGTH_LONG).show()
                        viewModel.resetRemindState()
                    }
                    is Resource.Error -> {
                        binding.btnBulkRemind.isEnabled = true
                        Snackbar.make(binding.root, resource.message ?: "Gửi nhắc nợ thất bại", Snackbar.LENGTH_LONG).show()
                        viewModel.resetRemindState()
                    }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.exportState.collectLatest { resource ->
                resource ?: return@collectLatest
                when (resource) {
                    is Resource.Loading -> {
                        binding.btnExportReport.isEnabled = false
                    }
                    is Resource.Success -> {
                        binding.btnExportReport.isEnabled = true
                        val export = resource.data
                        if (export != null) {
                            try {
                                PdfExportUtils.exportCsvAndShare(
                                    context = requireContext(),
                                    fileName = export.filename,
                                    csvContent = export.csvContent,
                                    chooserTitle = "Chia sẻ báo cáo công nợ CSV"
                                )
                                Snackbar.make(
                                    binding.root,
                                    getString(R.string.rc_export_success, export.filename),
                                    Snackbar.LENGTH_LONG
                                ).show()
                            } catch (e: Exception) {
                                Snackbar.make(
                                    binding.root,
                                    "Không thể xuất tệp CSV: ${e.message}",
                                    Snackbar.LENGTH_LONG
                                ).show()
                            }
                        }
                        viewModel.resetExportState()
                    }
                    is Resource.Error -> {
                        binding.btnExportReport.isEnabled = true
                        Snackbar.make(binding.root, resource.message ?: "Không xuất được báo cáo công nợ", Snackbar.LENGTH_LONG).show()
                        viewModel.resetExportState()
                    }
                }
            }
        }
    }

    private fun bindSummary(summary: DebtSummaryResponse) {
        currentDebtItems = summary.items
        binding.apply {
            tvTotalDebtAmount.text = CurrencyUtils.formatVND(summary.totalDebtAmount)
            tvOverdueCount.text = "${summary.totalOverdueInvoices} hóa đơn quá hạn"
            tvRoomsWithDebt.text = "${summary.roomsWithDebtCount} phòng đang còn nợ"

            tvOverdueDebtAmount.text = CurrencyUtils.formatVND(summary.overdueDebtAmount)
            tvOverdueTenantCount.text = "${summary.overdueTenantCount} khách quá hạn"
            tvCurrentMonthDebtAmount.text = CurrencyUtils.formatVND(summary.currentMonthDebtAmount)
            tvCurrentMonthTenantCount.text = "${summary.currentMonthTenantCount} khách kỳ này"
            tvCollectedThisMonthAmount.text = CurrencyUtils.formatVND(summary.collectedThisMonthAmount)
            tvCollectionRatePercent.text = String.format(Locale.US, "%.1f%%", summary.collectionRatePercent)

            if (summary.items.isEmpty()) {
                tvEmpty.visibility = View.VISIBLE
                rvDebts.visibility = View.GONE
                cardBulkRemind.isVisible = false
            } else {
                tvEmpty.visibility = View.GONE
                rvDebts.visibility = View.VISIBLE
                adapter.submitList(summary.items)
                val remindableCount = summary.items.count { it.tenantId != null }
                cardBulkRemind.isVisible = remindableCount > 0
                tvBulkRemindSubtitle.text = "Có $remindableCount khách thuê có thể nhận thông báo nhắc nợ"
            }
        }
    }

    private fun showSingleRemindDialog(item: RoomTenantDebtResponse) {
        val tenantId = item.tenantId
        if (tenantId == null) {
            Snackbar.make(binding.root, "Phòng chưa gắn người thuê có tài khoản", Snackbar.LENGTH_SHORT).show()
            return
        }
        val input = EditText(requireContext()).apply {
            setText(
                "Phòng ${item.roomCode ?: ""} còn dư nợ ${CurrencyUtils.formatVND(item.totalDebt)}. " +
                    "Vui lòng kiểm tra và thanh toán đúng hạn."
            )
            minLines = 3
            setPadding(40, 24, 40, 24)
        }
        AlertDialog.Builder(requireContext())
            .setTitle("Gửi nhắc nợ - ${item.tenantName ?: "Khách thuê"}")
            .setMessage("Hệ thống sẽ gửi thông báo trực tiếp tới tài khoản RoomCare của người thuê.")
            .setView(input)
            .setPositiveButton("Gửi nhắc nợ") { _, _ ->
                viewModel.sendDebtReminders(
                    tenantIds = listOf(tenantId),
                    customMessage = input.text?.toString()?.trim()?.ifEmpty { null }
                )
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun showBulkRemindDialog() {
        val debtors = currentDebtItems.filter { it.tenantId != null }
        if (debtors.isEmpty()) {
            Snackbar.make(binding.root, "Không có người thuê nào để gửi nhắc nợ", Snackbar.LENGTH_SHORT).show()
            return
        }
        val labels = debtors.map {
            "P.${it.roomCode ?: "-"} · ${it.tenantName ?: ""} (${CurrencyUtils.formatVND(it.totalDebt)})"
        }.toTypedArray()
        val checked = BooleanArray(debtors.size) { true }
        val customNote = EditText(requireContext()).apply {
            hint = "Lời nhắn kèm theo (tùy chọn)"
            minLines = 2
        }

        val footerLayout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 12, 48, 8)
            addView(customNote)
        }

        AlertDialog.Builder(requireContext())
            .setTitle("Chọn khách thuê nhận nhắc nợ")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setView(footerLayout)
            .setPositiveButton("Gửi nhắc nợ") { _, _ ->
                val selectedIds = debtors.indices
                    .filter { checked[it] }
                    .mapNotNull { debtors[it].tenantId }
                    .distinct()
                if (selectedIds.isEmpty()) {
                    Snackbar.make(binding.root, "Vui lòng chọn ít nhất 1 khách thuê", Snackbar.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                viewModel.sendDebtReminders(
                    tenantIds = selectedIds,
                    customMessage = customNote.text?.toString()?.trim()?.ifEmpty { null }
                )
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun setupRoomSpinner(rooms: List<RoomResponse>) {
        val labels = mutableListOf(getString(R.string.invoice_all_rooms))
        labels.addAll(rooms.map { "P.${it.roomCode} (${it.propertyName})" })
        val spinnerAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, labels)
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerRoomFilter.adapter = spinnerAdapter

        binding.spinnerRoomFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val roomId = if (position == 0) null else rooms.getOrNull(position - 1)?.id
                if (roomId != viewModel.currentRoomId) {
                    viewModel.loadDebts(roomId = roomId)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun showMonthPicker() {
        val options = mutableListOf(getString(R.string.invoice_all_months))
        val cal = Calendar.getInstance()
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        cal.add(Calendar.MONTH, 1)
        for (i in 0 until 12) {
            options.add(fmt.format(cal.time))
            cal.add(Calendar.MONTH, -1)
        }

        AlertDialog.Builder(requireContext())
            .setTitle("Lọc theo kỳ hóa đơn")
            .setItems(options.toTypedArray()) { _, which ->
                val month = if (which == 0) null else options[which]
                binding.btnMonthFilter.text = month ?: getString(R.string.invoice_all_months)
                viewModel.loadDebts(month = month)
            }
            .show()
    }

    private fun openInvoicePickerOrDetail(item: RoomTenantDebtResponse) {
        val invoices = item.unpaidInvoices
        if (invoices.isEmpty()) {
            item.latestInvoiceId?.let { navigateToInvoiceDetail(it) }
            return
        }
        if (invoices.size == 1) {
            navigateToInvoiceDetail(invoices[0].id)
            return
        }

        val labels = invoices.map {
            "Kỳ ${it.billingMonth} (${it.invoiceCode}) - Còn ${CurrencyUtils.formatVND(it.remainingAmount)}"
        }.toTypedArray()

        AlertDialog.Builder(requireContext())
            .setTitle("Chọn hóa đơn Phòng ${item.roomCode ?: ""}")
            .setItems(labels) { _, which ->
                navigateToInvoiceDetail(invoices[which].id)
            }
            .show()
    }

    private fun navigateToInvoiceDetail(invoiceId: Long) {
        val bundle = Bundle().apply { putLong("invoiceId", invoiceId) }
        findNavController().navigate(R.id.invoiceDetailFragment, bundle)
    }

    private fun showDebtHistory(item: RoomTenantDebtResponse) {
        if (item.tenantId != null) {
            viewModel.loadTenantDebtDetail(item.tenantId)
        } else {
            presentHistoryDialog(item)
        }
    }

    private fun presentHistoryDialog(item: RoomTenantDebtResponse) {
        val message = if (item.debtHistory.isEmpty()) {
            "Chưa có biến động công nợ"
        } else {
            item.debtHistory.joinToString("\n\n") { h ->
                val sign = if (h.amount.signum() >= 0) "+" else ""
                "[${h.occurredDate}] ${h.description}\nBiến động: $sign${CurrencyUtils.formatVND(h.amount)} • Dư nợ sau GD: ${CurrencyUtils.formatVND(h.balanceAfter)}"
            }
        }

        AlertDialog.Builder(requireContext())
            .setTitle("Lịch sử công nợ - ${item.tenantName ?: "P.${item.roomCode ?: ""}"}")
            .setMessage(message)
            .setPositiveButton("Đóng", null)
            .show()
    }

    private fun showContactOptions(item: RoomTenantDebtResponse) {
        val phone = item.tenantPhone
        if (phone.isNullOrBlank() && item.tenantId == null) {
            Snackbar.make(binding.root, "Chưa có thông tin người thuê cho phòng này", Snackbar.LENGTH_SHORT).show()
            return
        }

        val builder = AlertDialog.Builder(requireContext())
            .setTitle(item.tenantName ?: "Thông tin liên hệ")
            .setMessage("Phòng: ${item.roomCode ?: "-"}\nSĐT: ${phone ?: "Chưa cập nhật"}\nTổng nợ: ${CurrencyUtils.formatVND(item.totalDebt)}")

        if (!phone.isNullOrBlank()) {
            builder.setPositiveButton("Gọi điện") { _, _ ->
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                startActivity(intent)
            }
        }

        if (item.tenantId != null) {
            builder.setNeutralButton("Hồ sơ người thuê") { _, _ ->
                val bundle = Bundle().apply { putLong("tenantId", item.tenantId) }
                findNavController().navigate(R.id.tenantDetailFragment, bundle)
            }
        }

        builder.setNegativeButton(getString(R.string.cancel), null)
        builder.show()
    }

    private fun showLoading() {
        binding.progressBar.visibility = View.VISIBLE
        binding.layoutError.visibility = View.GONE
    }

    private fun hideAllStates() {
        binding.progressBar.visibility = View.GONE
        binding.layoutError.visibility = View.GONE
        binding.scrollContent.visibility = View.VISIBLE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
