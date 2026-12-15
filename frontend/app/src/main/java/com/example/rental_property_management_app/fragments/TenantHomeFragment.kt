package com.example.rental_property_management_app.fragments

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.databinding.FragmentTenantHomeBinding
import com.example.rental_property_management_app.utils.Constants
import com.example.rental_property_management_app.utils.CurrencyUtils
import com.example.rental_property_management_app.utils.DateUtils
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.viewmodels.TenantHomeViewModel
import kotlinx.coroutines.launch
import java.math.BigDecimal

class TenantHomeFragment : Fragment(R.layout.fragment_tenant_home) {
    private var _binding: FragmentTenantHomeBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val viewModel: TenantHomeViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentTenantHomeBinding.bind(view)
        val nav = findNavController()
        binding.room.setOnClickListener { nav.navigate(R.id.action_tenantHome_to_room) }
        binding.btnBrowseProperties.setOnClickListener { nav.navigate(R.id.tenantPropertyListFragment) }
        binding.btnMyBookings.setOnClickListener { nav.navigate(R.id.tenantBookingListFragment) }
        binding.contract.setOnClickListener { nav.navigate(R.id.action_tenantHome_to_contract) }
        binding.invoices.setOnClickListener { nav.navigate(R.id.action_tenantHome_to_invoices) }
        binding.btnDebts.setOnClickListener { nav.navigate(R.id.tenantDebtFragment) }
        binding.btnPaymentHistory.setOnClickListener { nav.navigate(R.id.paymentHistoryFragment) }
        binding.profile.setOnClickListener { nav.navigate(R.id.profileFragment) }
        binding.notificationBell.setOnClickListener { nav.navigate(R.id.notificationFragment) }
        binding.notifications.setOnClickListener { nav.navigate(R.id.notificationFragment) }
        binding.incidents.setOnClickListener { nav.navigate(R.id.incidentListFragment) }
        binding.btnQuickGuestScan.setOnClickListener { nav.navigate(R.id.guestStayFormFragment) }
        binding.btnGuestStays.setOnClickListener { nav.navigate(R.id.guestStayListFragment) }
        binding.retry.setOnClickListener { viewModel.refresh() }
        binding.sample.isVisible = Constants.USE_MOCK_TENANT_DATA

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.dashboard.collect { result ->
                binding.progress.isVisible = result is Resource.Loading
                binding.error.isVisible = result is Resource.Error
                binding.error.text = result.message
                binding.retry.isVisible = result is Resource.Error
                result.data?.let { data ->
                    binding.greeting.text = data.fullName
                    binding.avatar.text = profileInitials(data.fullName)
                    val hasRoom = !data.roomCode.isNullOrBlank()
                    binding.roomCode.text = data.roomCode ?: getString(R.string.rc_no_active_room)

                    val propContractText = listOfNotNull(
                        data.propertyName?.takeIf { it.isNotBlank() },
                        data.contractEndDate?.let { d ->
                            val fmt = DateUtils.parseApiDate(d)?.let(DateUtils::formatDate) ?: d
                            "Hết hạn HĐ: $fmt"
                        }
                    ).joinToString(" • ")
                    binding.tvPropertyContract.isVisible = propContractText.isNotEmpty()
                    binding.tvPropertyContract.text = propContractText

                    binding.btnBrowseProperties.isVisible = !hasRoom
                    binding.btnMyBookings.isVisible = !hasRoom

                    binding.roomStatusBadge.text = getString(
                        if (hasRoom) R.string.status_occupied else R.string.rc_no_room_badge
                    )
                    binding.roomStatusBadge.setBackgroundResource(
                        if (hasRoom) R.drawable.rc_badge_success else R.drawable.rc_badge
                    )
                    binding.roomStatusBadge.setTextColor(
                        ContextCompat.getColor(
                            requireContext(),
                            if (hasRoom) R.color.success else R.color.rc_brand
                        )
                    )

                    binding.tvInvoiceMonthBadge.text =
                        data.latestInvoiceMonth?.let { "Kỳ $it" } ?: "Kỳ hiện tại"

                    binding.amount.text = data.amountDue?.let(CurrencyUtils::formatVND)
                        ?: getString(R.string.rc_no_amount_due)
                    binding.dueDate.isVisible = data.dueDate != null
                    binding.dueDate.text = data.dueDate?.let { value ->
                        getString(
                            R.string.rc_tenant_due_date,
                            DateUtils.parseApiDate(value)?.let(DateUtils::formatDate) ?: value
                        )
                    }

                    val hasBreakdown = data.roomRent != null ||
                        data.utilityAndServiceAmount != null ||
                        data.previousDebt != null ||
                        data.totalDebt != null
                    binding.llFeeBreakdown.isVisible = hasBreakdown
                    binding.tvRentBreakdown.text =
                        CurrencyUtils.formatVND(data.roomRent ?: BigDecimal.ZERO)
                    binding.tvUtilityBreakdown.text =
                        CurrencyUtils.formatVND(data.utilityAndServiceAmount ?: BigDecimal.ZERO)
                    binding.tvDebtBreakdown.text =
                        CurrencyUtils.formatVND(data.totalDebt ?: data.previousDebt ?: BigDecimal.ZERO)

                    val latestId = data.latestInvoiceId
                    val hasPayable = latestId != null && (data.amountDue ?: BigDecimal.ZERO).signum() > 0
                    binding.btnPayNow.isVisible = hasPayable || data.overdueInvoiceCount > 0
                    binding.btnPayNow.setOnClickListener {
                        if (hasPayable) {
                            nav.navigate(R.id.qrPaymentFragment, bundleOf("invoiceId" to latestId))
                        } else {
                            nav.navigate(R.id.tenantInvoiceFragment)
                        }
                    }

                    bindRecentUpdates(data.recentUpdates)
                    binding.notifications.text =
                        getString(R.string.rc_notifications_with_count, data.unreadCount)
                }
            }
        }
    }

    private fun bindRecentUpdates(updates: List<String>) {
        val container = binding.llRecentUpdates
        container.removeAllViews()
        container.isVisible = updates.isNotEmpty()
        if (updates.isEmpty()) return

        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density
        updates.forEachIndexed { idx, line ->
            val tv = TextView(ctx).apply {
                text = "• $line"
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_ink))
                setBackgroundResource(R.drawable.rc_soft_banner)
                setPadding((10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (6 * density).toInt()
                    if (idx == updates.lastIndex) bottomMargin = (8 * density).toInt()
                }
            }
            container.addView(tv)
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
