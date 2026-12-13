package com.example.rental_property_management_app.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.rental_property_management_app.models.MyRoom
import com.example.rental_property_management_app.models.TenantPayment
import com.example.rental_property_management_app.models.UtilityRecordResponse
import com.example.rental_property_management_app.repositories.TenantPortalRepository
import com.example.rental_property_management_app.utils.Resource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MyRoomViewModel : ViewModel() {
    private val repository = TenantPortalRepository()
    private val _room = MutableStateFlow<Resource<MyRoom>>(Resource.Loading())
    val room = _room.asStateFlow()

    private val _utilities = MutableStateFlow<Resource<List<UtilityRecordResponse>>>(Resource.Loading())
    val utilities = _utilities.asStateFlow()

    private val _recentPayments = MutableStateFlow<Resource<List<TenantPayment>>>(Resource.Loading())
    val recentPayments = _recentPayments.asStateFlow()

    init {
        load()
    }

    fun load() {
        _room.value = Resource.Loading()
        _utilities.value = Resource.Loading()
        _recentPayments.value = Resource.Loading()
        viewModelScope.launch { _room.value = repository.room() }
        viewModelScope.launch { _utilities.value = repository.utilities() }
        viewModelScope.launch {
            val res = repository.payments(0)
            _recentPayments.value = when (res) {
                is Resource.Success -> Resource.Success(res.data?.content.orEmpty())
                is Resource.Error -> Resource.Error(res.message.orEmpty())
                is Resource.Loading -> Resource.Loading()
            }
        }
    }
}
