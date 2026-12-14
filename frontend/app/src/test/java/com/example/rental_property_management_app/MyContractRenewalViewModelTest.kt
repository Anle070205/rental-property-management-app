package com.example.rental_property_management_app

import com.example.rental_property_management_app.models.ContractRenewalRequest
import com.example.rental_property_management_app.models.MyContract
import com.example.rental_property_management_app.repositories.TenantRenewalDataSource
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.viewmodels.MyContractViewModel
import com.example.rental_property_management_app.viewmodels.canRequestRenewal
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MyContractRenewalViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun loadShowsPendingDecisionAndBlocksAnotherSubmission() = runTest(dispatcher) {
        val pending = request("PENDING")
        val source = FakeRenewalSource(requests = listOf(pending))
        val viewModel = MyContractViewModel(source)

        advanceUntilIdle()

        assertEquals("PENDING", viewModel.renewalStatus.value?.data?.status)
        assertFalse(canRequestRenewal("ACTIVE", 12L, pending))
        viewModel.requestRenewal(12L)
        advanceUntilIdle()
        assertEquals(0, source.requestCalls)
    }

    @Test
    fun successfulRequestMovesToPendingAndRepeatedTapSendsOnlyOnce() = runTest(dispatcher) {
        val source = FakeRenewalSource(requests = emptyList(), requestResult = request("PENDING"))
        val viewModel = MyContractViewModel(source)
        advanceUntilIdle()

        viewModel.requestRenewal(12L)
        advanceUntilIdle()
        viewModel.requestRenewal(12L)
        advanceUntilIdle()

        assertEquals(1, source.requestCalls)
        assertEquals("PENDING", viewModel.renewalStatus.value?.data?.status)
        assertFalse(source.requestKeys.single().isBlank())
    }

    @Test
    fun approvedBlocksNewRequestButRejectedAllowsASeparateRequest() = runTest(dispatcher) {
        assertFalse(canRequestRenewal("ACTIVE", 12L, request("APPROVED")))
        assertTrue(canRequestRenewal("ACTIVE", 12L, request("REJECTED")))
        assertFalse(canRequestRenewal("SIGNED", 12L, request("REJECTED")))
    }

    private fun request(status: String) = ContractRenewalRequest(
        id = 1L,
        contractId = 12L,
        contractCode = "HD-12",
        tenantId = 4L,
        tenantName = "Tenant",
        landlordId = 2L,
        landlordName = "Landlord",
        propertyName = "Property",
        roomCode = "101",
        sourceEndDate = "2027-01-01",
        status = status,
        tenantMessage = null,
        responseNote = null,
        renewalContractId = if (status == "APPROVED") 15L else null,
        renewalContractCode = null,
        renewalStartDate = null,
        renewalEndDate = null,
        createdAt = null,
        respondedAt = null
    )

    private class FakeRenewalSource(
        var requests: List<ContractRenewalRequest>,
        private val requestResult: ContractRenewalRequest? = null
    ) : TenantRenewalDataSource {
        var requestCalls = 0
        val requestKeys = mutableListOf<String>()

        override suspend fun contract(): Resource<MyContract> = Resource.Success(
            MyContract(12L, "ACTIVE", "2026-01-01", "2027-01-01", BigDecimal("100"), BigDecimal.ZERO, "terms")
        )

        override suspend fun renewalRequests(): Resource<List<ContractRenewalRequest>> = Resource.Success(requests)

        override suspend fun requestRenewal(contractId: Long, requestKey: String): Resource<ContractRenewalRequest> {
            requestCalls++
            requestKeys += requestKey
            val response = requireNotNull(requestResult)
            requests = listOf(response)
            return Resource.Success(response)
        }
    }
}
