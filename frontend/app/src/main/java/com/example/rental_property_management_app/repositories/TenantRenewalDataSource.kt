package com.example.rental_property_management_app.repositories

import com.example.rental_property_management_app.models.ContractRenewalRequest
import com.example.rental_property_management_app.models.MyContract
import com.example.rental_property_management_app.utils.Resource

interface TenantRenewalDataSource {
    suspend fun contract(): Resource<MyContract>
    suspend fun renewalRequests(): Resource<List<ContractRenewalRequest>>
    suspend fun requestRenewal(contractId: Long, requestKey: String): Resource<ContractRenewalRequest>
}
