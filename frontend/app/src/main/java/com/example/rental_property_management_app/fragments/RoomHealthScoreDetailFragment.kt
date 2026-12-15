package com.example.rental_property_management_app.fragments

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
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
import com.example.rental_property_management_app.databinding.FragmentRoomHealthScoreDetailBinding
import com.example.rental_property_management_app.models.HealthActionResponse
import com.example.rental_property_management_app.models.HealthFactorResponse
import com.example.rental_property_management_app.models.HealthTrendPointResponse
import com.example.rental_property_management_app.models.RoomHealthScoreResponse
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.viewmodels.HealthScoreViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class RoomHealthScoreDetailFragment : Fragment() {

    private var _binding: FragmentRoomHealthScoreDetailBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HealthScoreViewModel by viewModels()
    private var roomId: Long = 0L
    private var selectedMonth: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRoomHealthScoreDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        roomId = arguments?.getLong("roomId", 0L) ?: 0L
        selectedMonth = arguments?.getString("month")?.takeIf { it.isNotBlank() }

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.swipeRefresh.setOnRefreshListener { reload() }
        binding.btnRetry.setOnClickListener { reload() }
        binding.btnViewRoomDetail.setOnClickListener {
            if (roomId > 0L) {
                findNavController().navigate(R.id.roomDetailFragment, bundleOf("roomId" to roomId))
            }
        }

        observeState()
        reload()
    }

    private fun reload() {
        if (roomId <= 0L) {
            binding.scrollContent.visibility = View.GONE
            binding.progressBar.visibility = View.GONE
            binding.layoutError.visibility = View.VISIBLE
            binding.tvError.text = "Không tìm thấy thông tin phòng"
            return
        }
        viewModel.loadRoomHealthScore(roomId, selectedMonth)
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.roomScoreState.collectLatest { resource ->
                when (resource) {
                    null, is Resource.Loading -> {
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
                        resource.data?.let { bindDetail(it) }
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

    private fun bindDetail(detail: RoomHealthScoreResponse) {
        val ctx = requireContext()
        binding.toolbar.title = "Health Score ${detail.roomCode}"

        val (fgColorRes, bgColorRes) = scorePalette(detail.totalScore)
        val fgColor = ContextCompat.getColor(ctx, fgColorRes)
        val bgColor = ContextCompat.getColor(ctx, bgColorRes)

        binding.apply {
            tvScoreCircle.text = detail.totalScore.toString()
            tvScoreCircle.setTextColor(fgColor)
            tvScoreCircle.backgroundTintList = ColorStateList.valueOf(bgColor)

            tvRoomTitle.text = "Phòng ${detail.roomCode}"
            tvRatingBadge.text = detail.ratingLabel
            tvRatingBadge.setTextColor(fgColor)
            tvRatingBadge.backgroundTintList = ColorStateList.valueOf(bgColor)

            tvRoomSubtitle.text = buildString {
                append(detail.propertyName)
                if (!detail.tenantName.isNullOrBlank()) {
                    append(" • ${detail.tenantName}")
                }
            }

            tvTrendSummary.text = when (detail.trend) {
                "UP" -> "↑ +${detail.scoreDelta} điểm so với tháng trước"
                "DOWN" -> "↓ ${detail.scoreDelta} điểm so với tháng trước"
                else -> "→ Ổn định so với tháng trước"
            }
            tvTrendSummary.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    when (detail.trend) {
                        "UP" -> R.color.health_good
                        "DOWN" -> R.color.health_risk
                        else -> R.color.rc_muted
                    }
                )
            )

            progressHero.progress = detail.totalScore.coerceIn(0, 100)
            progressHero.setIndicatorColor(fgColor)

            tvUpdatedAt.isVisible = !detail.updatedAt.isNullOrBlank()
            tvUpdatedAt.text = "Cập nhật: ${detail.updatedAt?.take(10).orEmpty()}"

            if (detail.reasonsForDeduction.isNotEmpty()) {
                tvDeductionSummary.isVisible = true
                tvDeductionSummary.text = detail.reasonsForDeduction.joinToString("\n") { "• $it" }
            } else {
                tvDeductionSummary.isVisible = false
            }
        }

        renderMonthlyTrend(detail.monthlyTrend)
        renderFactors(detail.summaryFactors.ifEmpty { detail.factors })
        renderSuggestedActions(detail.suggestedActions, detail.recommendations, detail.roomId, detail.roomCode)
    }

    private fun renderMonthlyTrend(points: List<HealthTrendPointResponse>) {
        val container = binding.llMonthlyTrend
        container.removeAllViews()
        val ctx = requireContext()
        if (points.isEmpty()) {
            val emptyTv = TextView(ctx).apply {
                text = "Chưa có dữ liệu xu hướng 6 tháng"
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_muted))
                textSize = 12f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.MATCH_PARENT
                )
            }
            container.addView(emptyTv)
            return
        }

        val density = ctx.resources.displayMetrics.density
        val maxBarPx = (78 * density).toInt()
        points.forEach { point ->
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            val scoreTv = TextView(ctx).apply {
                text = point.score.toString()
                textSize = 11f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_ink))
            }
            val (fgRes, _) = scorePalette(point.score)
            val barH = ((point.score.coerceIn(0, 100) / 100f) * maxBarPx).toInt().coerceAtLeast((8 * density).toInt())
            val barView = View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams((18 * density).toInt(), barH).apply {
                    topMargin = (4 * density).toInt()
                    bottomMargin = (4 * density).toInt()
                }
                setBackgroundResource(R.drawable.bg_badge_rounded)
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, fgRes))
            }
            val labelTv = TextView(ctx).apply {
                text = point.label
                textSize = 11f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_muted))
            }
            col.addView(scoreTv)
            col.addView(barView)
            col.addView(labelTv)
            container.addView(col)
        }
    }

    private fun renderFactors(factors: List<HealthFactorResponse>) {
        val container = binding.llFactorsContainer
        container.removeAllViews()
        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density

        if (factors.isEmpty()) {
            val emptyTv = TextView(ctx).apply {
                text = "Chưa có dữ liệu phân tích yếu tố"
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_muted))
                textSize = 13f
            }
            container.addView(emptyTv)
            return
        }

        factors.forEachIndexed { index, factor ->
            val ratioPercent = if (factor.maxScore > 0) {
                ((factor.score.toFloat() / factor.maxScore) * 100f).toInt().coerceIn(0, 100)
            } else {
                0
            }
            val colorRes = when {
                factor.status.equals("GOOD", ignoreCase = true) || ratioPercent >= 80 -> R.color.health_good
                factor.status.equals("WARNING", ignoreCase = true) || ratioPercent >= 60 -> R.color.health_warning
                else -> R.color.health_risk
            }
            val color = ContextCompat.getColor(ctx, colorRes)

            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) topMargin = (14 * density).toInt()
                }
            }
            val nameTv = TextView(ctx).apply {
                text = "${factor.factorName} (${factor.weightPercent}%)"
                textSize = 14f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_ink))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val valueTv = TextView(ctx).apply {
                text = "${factor.score}/${factor.maxScore}"
                textSize = 13f
                setTextColor(color)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            header.addView(nameTv)
            header.addView(valueTv)

            val progress = LinearProgressIndicator(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * density).toInt() }
                max = 100
                progress = ratioPercent
                setIndicatorColor(color)
                trackColor = ContextCompat.getColor(ctx, R.color.rc_line_soft)
                trackCornerRadius = (8 * density).toInt()
                trackThickness = (7 * density).toInt()
            }

            val detailTv = TextView(ctx).apply {
                text = factor.detail
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_muted))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (4 * density).toInt() }
            }

            container.addView(header)
            container.addView(progress)
            container.addView(detailTv)
        }
    }

    private fun renderSuggestedActions(
        actions: List<HealthActionResponse>,
        fallbackRecommendations: List<String>,
        roomId: Long,
        roomCode: String
    ) {
        val container = binding.llSuggestedActions
        container.removeAllViews()
        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density

        val items = if (actions.isNotEmpty()) {
            actions
        } else {
            fallbackRecommendations.map {
                HealthActionResponse(
                    title = it,
                    subtitle = "Nhấn để mở màn hình phòng $roomCode",
                    actionType = "ROOM"
                )
            }
        }

        if (items.isEmpty()) {
            val tv = TextView(ctx).apply {
                text = "Phòng đang vận hành ổn định, tiếp tục duy trì chăm sóc hiện tại."
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_brand_dark))
                textSize = 13f
            }
            container.addView(tv)
            return
        }

        items.forEachIndexed { index, action ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.rc_panel)
                setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) topMargin = (8 * density).toInt()
                }
            }

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val titleTv = TextView(ctx).apply {
                text = action.title
                textSize = 13f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_ink))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val subTv = TextView(ctx).apply {
                text = action.subtitle
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, R.color.rc_muted))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (2 * density).toInt() }
            }
            textCol.addView(titleTv)
            textCol.addView(subTv)

            val btnGo = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = actionButtonLabel(action.actionType)
                textSize = 11f
                setOnClickListener { handleActionNavigation(action.actionType, roomId) }
            }

            card.addView(textCol)
            card.addView(btnGo)
            container.addView(card)
        }
    }

    private fun actionButtonLabel(actionType: String): String {
        val upper = actionType.uppercase()
        return when {
            upper.contains("PAYMENT") || upper.contains("DEBT") || upper.contains("INVOICE") -> "Công nợ"
            upper.contains("CONTRACT") -> "Hợp đồng"
            upper.contains("INCIDENT") || upper.contains("MAINTENANCE") -> "Sự cố"
            upper.contains("UTILITY") -> "Điện nước"
            else -> "Mở phòng"
        }
    }

    private fun handleActionNavigation(actionType: String, roomId: Long) {
        val nav = findNavController()
        val upper = actionType.uppercase()
        when {
            upper.contains("PAYMENT") || upper.contains("DEBT") || upper.contains("INVOICE") -> nav.navigate(R.id.debtFragment)
            upper.contains("CONTRACT") -> nav.navigate(R.id.contractListFragment, bundleOf("roomId" to roomId))
            upper.contains("INCIDENT") || upper.contains("MAINTENANCE") -> nav.navigate(R.id.incidentListFragment)
            upper.contains("UTILITY") -> nav.navigate(R.id.utilityFragment)
            else -> nav.navigate(R.id.roomDetailFragment, bundleOf("roomId" to roomId))
        }
    }

    private fun scorePalette(score: Int): Pair<Int, Int> = when {
        score >= 80 -> R.color.health_good to R.color.health_good_bg
        score >= 60 -> R.color.health_warning to R.color.health_warning_bg
        else -> R.color.health_risk to R.color.health_risk_bg
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
