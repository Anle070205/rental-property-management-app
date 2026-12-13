package com.example.rental_property_management_app.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.rental_property_management_app.models.TenantDebtResponse
import com.example.rental_property_management_app.repositories.TenantPortalRepository
import com.example.rental_property_management_app.utils.Resource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TenantDebtViewModel : ViewModel() {
    private val repository = TenantPortalRepository()
    private val _state = MutableStateFlow<Resource<TenantDebtResponse>>(Resource.Loading())
    val state: StateFlow<Resource<TenantDebtResponse>> = _state.asStateFlow()

    fun refresh() {
        _state.value = Resource.Loading()
        viewModelScope.launch {
            _state.value = repository.debts()
        }
    }
}
