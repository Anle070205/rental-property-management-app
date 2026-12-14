package com.roomcare.backend;

import com.roomcare.backend.dto.contract.RenewalRequestCreate;
import com.roomcare.backend.dto.contract.RenewalRequestDecision;
import com.roomcare.backend.entity.*;
import com.roomcare.backend.repository.ContractRenewalRequestRepository;
import com.roomcare.backend.repository.ContractRepository;
import com.roomcare.backend.service.ContractRenewalService;
import com.roomcare.backend.service.ContractService;
import com.roomcare.backend.service.NotificationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ContractRenewalServiceTest {
    private ContractRenewalRequestRepository requests;
    private ContractRepository contracts;
    private ContractService contractService;
    private NotificationService notifications;
    private ContractRenewalService service;
    private User tenantUser;
    private User landlord;
    private Contract contract;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        requests = mock(ContractRenewalRequestRepository.class);
        contracts = mock(ContractRepository.class);
        contractService = mock(ContractService.class);
        notifications = mock(NotificationService.class);
        service = new ContractRenewalService(requests, contracts, contractService, notifications);

        tenantUser = user(20L, "Tenant");
        landlord = user(10L, "Landlord");
        tenant = new Tenant();
        tenant.setId(30L);
        tenant.setFullName("Tenant");
        tenant.setUser(tenantUser);
        tenant.setLandlord(landlord);
        contract = activeContract();
    }

    @Test
    void createsPersistentPendingRequestAndNotifiesOnlyContractLandlord() {
        String key = "778ed345-5f08-44ad-a696-1359f65a2c8c";
        when(requests.findByRequestKey(key)).thenReturn(Optional.empty());
        when(contracts.findByIdForUpdate(100L)).thenReturn(Optional.of(contract));
        when(requests.findFirstByPendingContractId(100L)).thenReturn(Optional.empty());
        when(requests.saveAndFlush(any())).thenAnswer(invocation -> {
            ContractRenewalRequest saved = invocation.getArgument(0);
            saved.setId(500L);
            return saved;
        });

        var response = service.request(tenantUser, 100L, key, new RenewalRequestCreate("Xin gia hạn"));

        assertEquals(ContractRenewalStatus.PENDING, response.status());
        assertEquals(100L, response.contractId());
        assertEquals("Xin gia hạn", response.tenantMessage());
        verify(notifications).createNotification(eq(landlord), eq(NotificationType.CONTRACT), anyString(), anyString(), eq(500L));
        verify(requests).saveAndFlush(argThat(r -> r.getPendingContractId().equals(100L)));
    }

    @Test
    void sameIdempotencyKeyReturnsSameRequestAndPendingContractCannotBeDuplicated() {
        String key = "778ed345-5f08-44ad-a696-1359f65a2c8c";
        ContractRenewalRequest existing = pendingRequest(501L);
        when(requests.findByRequestKey(key)).thenReturn(Optional.of(existing));

        assertEquals(501L, service.request(tenantUser, 100L, key, null).id());
        verify(contracts, never()).findByIdForUpdate(anyLong());
        verify(notifications, never()).createNotification(any(), any(), anyString(), anyString(), any());

        when(requests.findByRequestKey("d7415c11-1037-40dd-b6fd-aad6e91c9c73")).thenReturn(Optional.empty());
        when(contracts.findByIdForUpdate(100L)).thenReturn(Optional.of(contract));
        when(requests.findFirstByPendingContractId(100L)).thenReturn(Optional.of(existing));
        assertEquals(501L, service.request(tenantUser, 100L, "d7415c11-1037-40dd-b6fd-aad6e91c9c73", null).id());
        verify(requests, never()).saveAndFlush(any());
    }

    @Test
    void tenantCannotRequestRenewalForSomeoneElsesContract() {
        User other = user(99L, "Other tenant");
        when(requests.findByRequestKey(anyString())).thenReturn(Optional.empty());
        when(contracts.findByIdForUpdate(100L)).thenReturn(Optional.of(contract));

        assertThrows(ResponseStatusException.class,
                () -> service.request(other, 100L, "778ed345-5f08-44ad-a696-1359f65a2c8c", null));
        verify(requests, never()).saveAndFlush(any());
        verify(notifications, never()).createNotification(any(), any(), anyString(), anyString(), any());
    }

    @Test
    void approvalCreatesOnlyDraftAndNotifiesTenant() {
        ContractRenewalRequest pending = pendingRequest(502L);
        Contract draft = new Contract();
        draft.setId(777L);
        draft.setContractCode("HD-DRAFT");
        draft.setStartDate(LocalDate.of(2027, 1, 1));
        draft.setEndDate(LocalDate.of(2027, 12, 31));
        draft.setStatus(ContractStatus.DRAFT);
        when(requests.findByIdForUpdate(502L)).thenReturn(Optional.of(pending));
        when(contractService.createRenewalDraft(landlord.getId(), 100L)).thenReturn(draft);
        when(requests.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.decide(landlord, 502L,
                new RenewalRequestDecision(ContractRenewalStatus.APPROVED, "Đã duyệt"));

        assertEquals(ContractRenewalStatus.APPROVED, result.status());
        assertEquals(777L, result.renewalContractId());
        assertEquals("Đã duyệt", result.responseNote());
        assertEquals(ContractStatus.ACTIVE, contract.getStatus());
        assertNull(pending.getPendingContractId());
        verify(notifications).createNotification(eq(tenantUser), eq(NotificationType.CONTRACT), anyString(), anyString(), eq(502L));
    }

    @Test
    void repeatedDecisionIsIdempotentAndWrongLandlordIsDenied() {
        ContractRenewalRequest rejected = pendingRequest(503L);
        rejected.setStatus(ContractRenewalStatus.REJECTED);
        rejected.setPendingContractId(null);
        rejected.setResponseNote("Lịch chưa phù hợp");
        when(requests.findByIdForUpdate(503L)).thenReturn(Optional.of(rejected));

        var result = service.decide(landlord, 503L,
                new RenewalRequestDecision(ContractRenewalStatus.REJECTED, "Ghi chú khác"));
        assertEquals("Lịch chưa phù hợp", result.responseNote());
        verify(contractService, never()).createRenewalDraft(anyLong(), anyLong());
        verify(notifications, never()).createNotification(any(), any(), anyString(), anyString(), any());

        assertThrows(ResponseStatusException.class, () -> service.decide(user(99L, "Other"), 503L,
                new RenewalRequestDecision(ContractRenewalStatus.APPROVED, null)));
    }

    private ContractRenewalRequest pendingRequest(long id) {
        ContractRenewalRequest request = new ContractRenewalRequest();
        request.setId(id);
        request.setContract(contract);
        request.setTenant(tenant);
        request.setLandlord(landlord);
        request.setStatus(ContractRenewalStatus.PENDING);
        request.setPendingContractId(contract.getId());
        request.setRequestKey("778ed345-5f08-44ad-a696-1359f65a2c8c");
        return request;
    }

    private Contract activeContract() {
        Property property = new Property();
        property.setId(40L);
        property.setName("Property");
        Room room = new Room();
        room.setId(50L);
        room.setRoomCode("101");
        room.setProperty(property);
        Contract value = new Contract();
        value.setId(100L);
        value.setContractCode("HD-100");
        value.setTenant(tenant);
        value.setLandlord(landlord);
        value.setProperty(property);
        value.setRoom(room);
        value.setStatus(ContractStatus.ACTIVE);
        value.setStartDate(LocalDate.of(2026, 1, 1));
        value.setEndDate(LocalDate.of(2026, 12, 31));
        value.setMonthlyRent(new BigDecimal("2000000"));
        value.setDepositAmount(BigDecimal.ZERO);
        return value;
    }

    private User user(long id, String name) {
        User value = new User();
        value.setId(id);
        value.setFullName(name);
        return value;
    }
}
