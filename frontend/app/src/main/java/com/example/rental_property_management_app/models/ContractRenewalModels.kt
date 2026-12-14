package com.example.rental_property_management_app.models

data class ContractRenewalRequest(
    val id: Long,
    val contractId: Long,
    val contractCode: String,
    val tenantId: Long,
    val tenantName: String,
    val landlordId: Long,
    val landlordName: String,
    val propertyName: String,
    val roomCode: String,
    val sourceEndDate: String,
    val status: String,
    val tenantMessage: String?,
    val responseNote: String?,
    val renewalContractId: Long?,
    val renewalContractCode: String?,
    val renewalStartDate: String?,
    val renewalEndDate: String?,
    val createdAt: String?,
    val respondedAt: String?
)

data class CreateRenewalRequest(val message: String? = null)

data class RenewalRequestDecision(
    val status: String,
    val responseNote: String? = null
)
