package com.example.rental_property_management_app.repositories

import com.example.rental_property_management_app.models.ApiResponse
import com.example.rental_property_management_app.models.CreateRenewalRequest
import com.example.rental_property_management_app.models.SubmitPaymentProofRequest
import com.example.rental_property_management_app.models.TenantInvoiceStatus
import com.example.rental_property_management_app.network.RetrofitClient
import retrofit2.Response
import com.example.rental_property_management_app.utils.Constants

class TenantPortalRepository : TenantRenewalDataSource {
    private val api = RetrofitClient.apiService

    suspend fun invoices(month: String?, status: TenantInvoiceStatus?, page: Int) =
        apiResult({ api.tenantInvoices(month, status, page) }) { response ->
            response.data?.let {
                if (Constants.USE_MOCK_TENANT_DATA && it.totalElements == 0L) MockData.invoicePage(month, status, it)
                else it
            }
        }

    suspend fun invoice(id: Long) = apiResult({
        val response = api.tenantInvoice(id)
        val sample = if (Constants.USE_MOCK_TENANT_DATA && response.code() == 404) MockData.invoice(id) else null
        if (sample == null) response else {
            response.errorBody()?.close()
            Response.success(ApiResponse(true, "", sample))
        }
    }) { it.data }

    suspend fun submitPaymentProof(invoiceId: Long, note: String?, proofUrl: String?) =
        apiResult({ api.submitTenantPaymentProof(invoiceId, SubmitPaymentProofRequest(note, proofUrl)) }) { it.data }

    suspend fun paymentInfo(invoiceId: Long) = apiResult({
        val response = api.tenantPaymentInfo(invoiceId)
        val sample = if (Constants.USE_MOCK_TENANT_DATA && response.code() == 404) MockData.paymentInfo(invoiceId) else null
        if (sample == null) response else {
            response.errorBody()?.close()
            Response.success(ApiResponse(true, "", sample))
        }
    }) { it.data }

    suspend fun payments(page: Int) = apiResult({ api.tenantPayments(page) }) { response ->
        response.data?.let {
            if (Constants.USE_MOCK_TENANT_DATA && it.totalElements == 0L) MockData.paymentPage(it) else it
        }
    }

    override suspend fun contract() = apiResult({ api.myContract() }) { response ->
        response.data?.let { if (Constants.USE_MOCK_TENANT_DATA && it.id == null) MockData.contract else it }
    }

    override suspend fun renewalRequests() = apiResult({ api.tenantRenewalRequests() }) { it.data ?: emptyList() }

    override suspend fun requestRenewal(contractId: Long, requestKey: String) =
        ApiResultHandler.execute { api.requestContractRenewal(contractId, requestKey, CreateRenewalRequest()) }

    suspend fun room() = apiResult({ api.myRoom() }) { response ->
        response.data?.let { if (Constants.USE_MOCK_TENANT_DATA && it.roomCode == null) MockData.room else it }
    }

    suspend fun dashboard() = apiResult({ api.tenantDashboard() }) { response ->
        response.data?.let { dashboard ->
            if (Constants.USE_MOCK_TENANT_DATA) MockData.fillDashboard(dashboard) else dashboard
        }
    }

    suspend fun debts() = apiResult({ api.tenantDebts() }) { it.data }

    suspend fun utilities() = apiResult({ api.tenantUtilities() }) { it.data ?: emptyList() }
}
