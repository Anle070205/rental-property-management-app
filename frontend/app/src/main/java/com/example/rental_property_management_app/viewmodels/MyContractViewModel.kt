package com.example.rental_property_management_app.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.rental_property_management_app.models.MyContract
import com.example.rental_property_management_app.models.ContractRenewalRequest
import com.example.rental_property_management_app.repositories.TenantPortalRepository
import com.example.rental_property_management_app.repositories.TenantRenewalDataSource
import com.example.rental_property_management_app.utils.Resource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class MyContractViewModel(
    private val repository: TenantRenewalDataSource = TenantPortalRepository()
) : ViewModel() {
    private val _contract = MutableStateFlow<Resource<MyContract>>(Resource.Loading())
    val contract = _contract.asStateFlow()
    private val _renewalStatus = MutableStateFlow<Resource<ContractRenewalRequest?>?>(null)
    val renewalStatus = _renewalStatus.asStateFlow()
    private val _renewalAction = MutableStateFlow<Resource<ContractRenewalRequest>?>(null)
    val renewalAction = _renewalAction.asStateFlow()
    private var retryKey: Pair<Long, String>? = null

    init { load() }

    fun load() {
        _contract.value = Resource.Loading()
        viewModelScope.launch {
            val result = repository.contract()
            _contract.value = result
            val contractId = (result as? Resource.Success)?.data?.id
            if (contractId != null) loadRenewalStatus(contractId)
            else _renewalStatus.value = Resource.Success(null)
        }
    }

    fun requestRenewal(id: Long) {
        if (_renewalAction.value is Resource.Loading) return
        val current = _renewalStatus.value?.data
        if (!canRequestRenewal(_contract.value.data?.status, id, current)) return
        val key = retryKey?.takeIf { it.first == id }?.second ?: UUID.randomUUID().toString().also { retryKey = id to it }
        _renewalAction.value = Resource.Loading()
        viewModelScope.launch {
            when (val result = repository.requestRenewal(id, key)) {
                is Resource.Success -> {
                    retryKey = null
                    _renewalAction.value = result
                    _renewalStatus.value = Resource.Success(result.data)
                }
                is Resource.Error -> _renewalAction.value = result
                is Resource.Loading -> Unit
            }
        }
    }

    fun clearRenewalError() {
        if (_renewalAction.value is Resource.Error) _renewalAction.value = null
    }

    fun clearRenewalAction() {
        if (_renewalAction.value !is Resource.Loading) _renewalAction.value = null
    }

    private suspend fun loadRenewalStatus(contractId: Long) {
        _renewalStatus.value = Resource.Loading()
        when (val result = repository.renewalRequests()) {
            is Resource.Success -> {
                val request = result.data.orEmpty().firstOrNull { it.contractId == contractId }
                _renewalStatus.value = Resource.Success(request)
            }
            is Resource.Error -> _renewalStatus.value = Resource.Error(result.message ?: "KhÃ´ng táº£i Ä‘Æ°á»£c tráº¡ng thÃ¡i gia háº¡n")
            is Resource.Loading -> Unit
        }
    }
}

internal fun canRequestRenewal(
    contractStatus: String?,
    contractId: Long?,
    renewal: ContractRenewalRequest?
): Boolean = contractStatus == "ACTIVE" && contractId != null && renewal?.status !in setOf("PENDING", "APPROVED")
