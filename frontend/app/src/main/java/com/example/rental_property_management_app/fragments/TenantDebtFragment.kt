package com.example.rental_property_management_app.fragments

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.databinding.FragmentTenantDebtBinding
import com.example.rental_property_management_app.models.DebtHistoryItemResponse
import com.example.rental_property_management_app.models.TenantDebtResponse
import com.example.rental_property_management_app.models.TenantInvoice
import com.example.rental_property_management_app.models.TenantInvoiceStatus
import com.example.rental_property_management_app.utils.CurrencyUtils
import com.example.rental_property_management_app.utils.DateUtils
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.viewmodels.TenantDebtViewModel
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class TenantDebtFragment : Fragment() {

    private var _binding: FragmentTenantDebtBinding? = null
    private val binding get() = _binding!!

    private val viewModel: TenantDebtViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTenantDebtBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.swipeRefresh.setOnRefreshListener { viewModel.refresh() }
        binding.btnRetry.setOnClickListener { viewModel.refresh() }

        observeState()
        viewModel.refresh()
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.state.collectLatest { resource ->
                when (resource) {
                    is Resource.Loading -> {
                        if (!binding.swipeRefresh.isRefreshing) {
                            binding.progressBar.visibility = View.VISIBLE
                        }
                        binding.layoutError.visibility = View.GONE
                    }
                    is Resource.Success -> {
                        binding.swipeRefresh.isRefreshing = false
                        binding.progressBar.visibility = View.GONE
                        binding.layoutError.visibility = View.GONE
                        binding.scrollContent.visibility = View.VISIBLE
                        resource.data?.let { bindDebt(it) }
                    }
                    is Resource.Error -> {
                        binding.swipeRefresh.isRefreshing = false
                        binding.progressBar.visibility = View.GONE
                        binding.scrollContent.visibility = View.GONE
                        binding.layoutError.visibility = View.VISIBLE
                        binding.tvError.text = resource.message ?: getString(R.string.error_loading)
                    }
                }
            }
        }
    }

    private fun bindDebt(data: TenantDebtResponse) {
        binding.apply {
            tvTotalDebt.text = CurrencyUtils.formatVND(data.totalDebt)
            tvOverdueSummary.text = when {
                data.totalDebt.signum() <= 0 -> "Không có công nợ quá hạn"
                data.overdueInvoiceCount > 0 ->
                    "${data.overdueInvoiceCount} hóa đơn quá hạn • Trễ tối đa ${data.maxDaysOverdue} ngày"
                else -> "${data.unpaidInvoices.size} hóa đơn chưa thanh toán (trong hạn)"
            }
            tvRoomRentDebt.text = CurrencyUtils.formatVND(data.roomRentDebt)
            tvUtilityServiceDebt.text = CurrencyUtils.formatVND(data.utilityServiceDebt)
            tvPreviousDebt.text = CurrencyUtils.formatVND(data.previousDebt)
        }

        renderUnpaidInvoices(data.unpaidInvoices)
        renderDebtHistory(data.history)
    }

    private fun renderUnpaidInvoices(invoices: List<TenantInvoice>) {
        val container = binding.llUnpaidInvoices
        container.removeAllViews()
        if (invoices.isEmpty()) {
            binding.tvNoUnpaidInvoices.visibility = View.VISIBLE
            container.visibility = View.GONE
            return
        }
        binding.tvNoUnpaidInvoices.visibility = View.GONE
        container.visibility = View.VISIBLE

        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density
        invoices.forEachIndexed { index, inv ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.rc_panel)
                setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) topMargin = (8 * density).toInt()
                }
                setOnClickListener {
                    findNavController().navigate(R.id.tenantInvoiceDetailFragment, bundleOf("invoiceId" to inv.id))
                }
            }

            val left = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val codeTv = TextView(ctx).apply {
                text = "Kỳ ${inv.billingMonth} · ${inv.invoiceCode}"
                textSize = 14f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_ink))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val dueStr = inv.dueDate?.let { DateUtils.parseApiDate(it)?.let(DateUtils::formatDate) ?: it } ?: "-"
            val statusStr = if (inv.status == TenantInvoiceStatus.OVERDUE) "Quá hạn" else "Chưa thanh toán"
            val subTv = TextView(ctx).apply {
                text = "Hạn: $dueStr • $statusStr"
                textSize = 12f
                setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (inv.status == TenantInvoiceStatus.OVERDUE) R.color.rc_danger else R.color.rc_muted
                    )
                )
            }
            val amtTv = TextView(ctx).apply {
                text = "Còn nợ: ${CurrencyUtils.formatVND(inv.remainingAmount)}"
                textSize = 13f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_danger))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (3 * density).toInt() }
            }
            left.addView(codeTv)
            left.addView(subTv)
            left.addView(amtTv)

            val btnPay = MaterialButton(ctx).apply {
                text = "Thanh toán"
                textSize = 11f
                setOnClickListener {
                    findNavController().navigate(R.id.qrPaymentFragment, bundleOf("invoiceId" to inv.id))
                }
            }

            card.addView(left)
            card.addView(btnPay)
            container.addView(card)
        }
    }

    private fun renderDebtHistory(history: List<DebtHistoryItemResponse>) {
        val container = binding.llDebtHistory
        container.removeAllViews()
        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density

        if (history.isEmpty()) {
            val tv = TextView(ctx).apply {
                text = "Chưa có lịch sử phát sinh hoặc thanh toán công nợ"
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_muted))
                textSize = 13f
            }
            container.addView(tv)
            return
        }

        history.forEachIndexed { index, item ->
            if (index > 0) {
                val divider = View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        (1 * density).toInt()
                    ).apply {
                        topMargin = (8 * density).toInt()
                        bottomMargin = (8 * density).toInt()
                    }
                    setBackgroundColor(ContextCompat.getColor(ctx, R.color.rc_line))
                }
                container.addView(divider)
            }

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val left = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val descTv = TextView(ctx).apply {
                text = item.description
                textSize = 13f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_ink))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val dateTv = TextView(ctx).apply {
                text = "${item.occurredDate} • Dư nợ sau GD: ${CurrencyUtils.formatVND(item.balanceAfter)}"
                textSize = 11f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_muted))
            }
            left.addView(descTv)
            left.addView(dateTv)

            val isCharge = item.amount.signum() >= 0
            val amountTv = TextView(ctx).apply {
                val sign = if (isCharge) "+" else ""
                text = "$sign${CurrencyUtils.formatVND(item.amount)}"
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, if (isCharge) R.color.rc_danger else R.color.success))
            }

            row.addView(left)
            row.addView(amountTv)
            container.addView(row)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
