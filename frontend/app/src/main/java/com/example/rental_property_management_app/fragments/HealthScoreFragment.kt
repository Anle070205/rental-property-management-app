package com.example.rental_property_management_app.fragments

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.adapters.HealthScoreAdapter
import com.example.rental_property_management_app.databinding.FragmentHealthScoreBinding
import com.example.rental_property_management_app.models.HealthScoreOverviewResponse
import com.example.rental_property_management_app.models.RoomHealthScoreResponse
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.viewmodels.HealthScoreViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class HealthScoreFragment : Fragment() {

    private var _binding: FragmentHealthScoreBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HealthScoreViewModel by viewModels()
    private lateinit var adapter: HealthScoreAdapter

    private var sortAscending = true
    private var lastOverview: HealthScoreOverviewResponse? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHealthScoreBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbar()
        setupRecyclerView()
        setupListeners()
        observeStates()

        updateMonthButtonLabel(viewModel.currentMonth)
        viewModel.loadHealthScores()

        val initialRoomId = arguments?.getLong("roomId", 0L) ?: 0L
        if (initialRoomId > 0L) {
            arguments?.remove("roomId")
            findNavController().navigate(
                R.id.roomHealthScoreDetailFragment,
                bundleOf("roomId" to initialRoomId, "month" to (viewModel.currentMonth ?: ""))
            )
        }
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }
        binding.btnMonthFilter.setOnClickListener {
            showMonthPicker()
        }
        binding.btnFormulaInfo.setOnClickListener {
            val formula = lastOverview?.formulaSummary
                ?: "Thanh toán đúng hạn 40% • Tình trạng hợp đồng 25% • Điện nước 20% • Sự cố/Bảo trì 15%"
            AlertDialog.Builder(requireContext())
                .setTitle("Thang điểm Health Score (0–100)")
                .setMessage(
                    "$formula\n\n" +
                        "Phân loại chuẩn RoomCare:\n" +
                        "• 80–100: Tốt\n" +
                        "• 60–79: Cần chú ý\n" +
                        "• 0–59: Rủi ro cao\n\n" +
                        "Điểm trung bình toàn nhà chỉ tính các phòng đang thuê (bỏ qua phòng trống và phòng bảo trì)."
                )
                .setPositiveButton("Đóng", null)
                .show()
        }
    }

    private fun setupRecyclerView() {
        adapter = HealthScoreAdapter { item ->
            findNavController().navigate(
                R.id.roomHealthScoreDetailFragment,
                bundleOf("roomId" to item.roomId, "month" to (viewModel.currentMonth ?: ""))
            )
        }
        binding.rvHealthScores.adapter = adapter
    }

    private fun setupListeners() {
        binding.chipGroupRating.setOnCheckedStateChangeListener { _, checkedIds ->
            val rating = when (checkedIds.firstOrNull()) {
                R.id.chipGood -> "GOOD"
                R.id.chipWarning -> "WARNING"
                R.id.chipRisk -> "RISK"
                else -> null
            }
            viewModel.loadHealthScores(ratingLevel = rating, month = viewModel.currentMonth)
        }

        binding.tvSortOrder.setOnClickListener {
            sortAscending = !sortAscending
            binding.tvSortOrder.text = if (sortAscending) "Điểm thấp trước ↕" else "Điểm cao trước ↕"
            lastOverview?.let { submitSortedRooms(it.roomScores) }
        }

        binding.swipeRefresh.setOnRefreshListener {
            viewModel.loadHealthScores()
        }

        binding.btnRetry.setOnClickListener {
            viewModel.loadHealthScores()
        }
    }

    private fun showMonthPicker() {
        val monthValues = mutableListOf<String?>(null)
        val displayLabels = mutableListOf("Tháng hiện tại")
        val cal = Calendar.getInstance()
        val apiFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val displayFmt = SimpleDateFormat("MM/yyyy", Locale.US)
        for (i in 0 until 6) {
            monthValues.add(apiFmt.format(cal.time))
            displayLabels.add("Tháng ${displayFmt.format(cal.time)}")
            cal.add(Calendar.MONTH, -1)
        }

        AlertDialog.Builder(requireContext())
            .setTitle("Chọn kỳ đánh giá Health Score")
            .setItems(displayLabels.toTypedArray()) { _, which ->
                val chosenMonth = monthValues[which]
                updateMonthButtonLabel(chosenMonth)
                viewModel.loadHealthScores(month = chosenMonth)
            }
            .show()
    }

    private fun updateMonthButtonLabel(month: String?) {
        binding.btnMonthFilter.text = if (month.isNullOrBlank()) {
            "Tháng này ▾"
        } else {
            val parts = month.split("-")
            if (parts.size == 2) "T${parts[1]}/${parts[0].takeLast(2)} ▾" else "$month ▾"
        }
    }

    private fun observeStates() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.overviewState.collectLatest { resource ->
                when (resource) {
                    is Resource.Loading -> showLoading()
                    is Resource.Success -> {
                        binding.swipeRefresh.isRefreshing = false
                        hideStates()
                        val overview = resource.data
                        if (overview != null) {
                            lastOverview = overview
                            bindOverview(overview)
                            submitSortedRooms(overview.roomScores)
                        }
                    }
                    is Resource.Error -> {
                        binding.swipeRefresh.isRefreshing = false
                        hideStates()
                        binding.layoutError.visibility = View.VISIBLE
                        binding.tvError.text = resource.message ?: getString(R.string.error_loading)
                        binding.scrollContent.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun bindOverview(overview: HealthScoreOverviewResponse) {
        val ctx = requireContext()
        val score = overview.averageScore.coerceIn(0, 100)
        val (fgRes, bgRes, statusText) = when {
            score >= 80 -> Triple(R.color.health_good, R.color.health_good_bg, "Tốt")
            score >= 60 -> Triple(R.color.health_warning, R.color.health_warning_bg, "Cần chú ý")
            else -> Triple(R.color.health_risk, R.color.health_risk_bg, "Rủi ro cao")
        }
        val fgColor = ContextCompat.getColor(ctx, fgRes)
        val bgColor = ContextCompat.getColor(ctx, bgRes)

        binding.apply {
            tvAvgScore.text = "$score/100"
            tvHeroStatusPill.text = statusText
            tvHeroStatusPill.setTextColor(fgColor)
            tvHeroStatusPill.backgroundTintList = ColorStateList.valueOf(bgColor)

            progressAvgScore.progress = score
            progressAvgScore.setIndicatorColor(fgColor)

            tvOccupiedScopeNote.text =
                "Chỉ tính ${overview.occupiedRoomsCount} phòng đang thuê (không tính ${overview.vacantRoomsCount} phòng trống & ${overview.maintenanceRoomsCount} bảo trì)"

            tvStatTotal.text = "Tổng: ${overview.totalRooms}"
            tvStatOccupied.text = "Thuê: ${overview.occupiedRoomsCount}"
            tvStatVacant.text = "Trống: ${overview.vacantRoomsCount}"
            tvStatMaintenance.text = "Bảo trì: ${overview.maintenanceRoomsCount}"

            val goodCount = overview.goodRoomsCount.coerceAtLeast(0)
            val warningCount = overview.warningRoomsCount.coerceAtLeast(0)
            val riskCount = overview.riskRoomsCount.coerceAtLeast(0)
            val sumWeights = goodCount + warningCount + riskCount

            setSegmentWeight(barGood, if (sumWeights == 0) 1f else goodCount.toFloat())
            setSegmentWeight(barWarning, if (sumWeights == 0) 1f else warningCount.toFloat())
            setSegmentWeight(barRisk, if (sumWeights == 0) 1f else riskCount.toFloat())

            tvGoodCount.text = "Tốt: $goodCount"
            tvWarningCount.text = "Cần chú ý: $warningCount"
            tvRiskCount.text = "Rủi ro cao: $riskCount"

            chipGood.text = "Tốt ($goodCount)"
            chipWarning.text = "Cần chú ý ($warningCount)"
            chipRisk.text = "Rủi ro ($riskCount)"

            tvFormulaNote.text = overview.formulaSummary.orEmpty()
        }
    }

    private fun setSegmentWeight(view: View, weightValue: Float) {
        val lp = view.layoutParams as LinearLayout.LayoutParams
        lp.weight = weightValue
        view.visibility = if (weightValue > 0f) View.VISIBLE else View.GONE
        view.layoutParams = lp
    }

    private fun submitSortedRooms(rooms: List<RoomHealthScoreResponse>) {
        val sorted = if (sortAscending) {
            rooms.sortedBy { it.totalScore }
        } else {
            rooms.sortedByDescending { it.totalScore }
        }
        if (sorted.isEmpty()) {
            binding.tvEmpty.visibility = View.VISIBLE
            binding.rvHealthScores.visibility = View.GONE
        } else {
            binding.tvEmpty.visibility = View.GONE
            binding.rvHealthScores.visibility = View.VISIBLE
            adapter.submitList(sorted)
        }
    }

    private fun showLoading() {
        binding.progressBar.visibility = View.VISIBLE
        binding.layoutError.visibility = View.GONE
    }

    private fun hideStates() {
        binding.progressBar.visibility = View.GONE
        binding.layoutError.visibility = View.GONE
        binding.scrollContent.visibility = View.VISIBLE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
