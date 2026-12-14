package com.example.rental_property_management_app.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.rental_property_management_app.databinding.ItemContractRenewalRequestBinding
import com.example.rental_property_management_app.models.ContractRenewalRequest

class ContractRenewalRequestAdapter(
    private val onDecision: (ContractRenewalRequest, String) -> Unit
) : ListAdapter<ContractRenewalRequest, ContractRenewalRequestAdapter.RequestHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RequestHolder = RequestHolder(
        ItemContractRenewalRequestBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: RequestHolder, position: Int) = holder.bind(getItem(position))

    inner class RequestHolder(private val binding: ItemContractRenewalRequestBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: ContractRenewalRequest) = with(binding) {
            tvContract.text = "${item.contractCode} • Phòng ${item.roomCode} - ${item.propertyName}"
            tvTenant.text = "Người thuê: ${item.tenantName}"
            tvPeriod.text = "Hợp đồng hiện tại đến ${item.sourceEndDate}"
            tvMessage.visibility = if (item.tenantMessage.isNullOrBlank()) View.GONE else View.VISIBLE
            tvMessage.text = "Lời nhắn: ${item.tenantMessage.orEmpty()}"
            tvStatus.text = when (item.status) {
                "PENDING" -> "Đang chờ xử lý"
                "APPROVED" -> "Đã chấp nhận${item.renewalContractCode?.let { " • Hợp đồng nháp $it" }.orEmpty()}"
                "REJECTED" -> "Đã từ chối"
                else -> item.status
            } + item.responseNote?.takeIf { it.isNotBlank() }?.let { "\nPhản hồi: $it" }.orEmpty()
            actions.visibility = if (item.status == "PENDING") View.VISIBLE else View.GONE
            btnApprove.setOnClickListener { onDecision(item, "APPROVED") }
            btnReject.setOnClickListener { onDecision(item, "REJECTED") }
        }
    }

    private companion object Diff : DiffUtil.ItemCallback<ContractRenewalRequest>() {
        override fun areItemsTheSame(oldItem: ContractRenewalRequest, newItem: ContractRenewalRequest) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: ContractRenewalRequest, newItem: ContractRenewalRequest) = oldItem == newItem
    }
}
