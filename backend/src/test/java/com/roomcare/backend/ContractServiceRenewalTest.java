package com.roomcare.backend;

import com.roomcare.backend.entity.*;
import com.roomcare.backend.repository.*;
import com.roomcare.backend.service.ContractService;
import com.roomcare.backend.service.NotificationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ContractServiceRenewalTest {
    private ContractRepository contracts;
    private RoomRepository rooms;
    private TenantRepository tenants;
    private UserRepository users;
    private RoommateRepository roommates;
    private ContractService service;
    private Contract source;

    @BeforeEach
    void setUp() {
        contracts = mock(ContractRepository.class);
        rooms = mock(RoomRepository.class);
        tenants = mock(TenantRepository.class);
        users = mock(UserRepository.class);
        roommates = mock(RoommateRepository.class);
        service = new ContractService(contracts, rooms, tenants, users, roommates, mock(NotificationService.class));

        User landlord = new User();
        landlord.setId(10L);
        Property property = new Property();
        property.setId(20L);
        property.setLandlord(landlord);
        Room room = new Room();
        room.setId(30L);
        room.setRoomCode("101");
        room.setProperty(property);
        Tenant tenant = new Tenant();
        tenant.setId(40L);
        source = new Contract();
        source.setId(50L);
        source.setContractCode("HD-OLD");
        source.setLandlord(landlord);
        source.setProperty(property);
        source.setRoom(room);
        source.setTenant(tenant);
        source.setStartDate(LocalDate.of(2026, 1, 1));
        source.setEndDate(LocalDate.of(2026, 12, 31));
        source.setMonthlyRent(new BigDecimal("2500000"));
        source.setDepositAmount(new BigDecimal("2500000"));
        source.setElectricityUnitPrice(new BigDecimal("3500"));
        source.setWaterUnitPrice(new BigDecimal("15000"));
        source.setWaterBillingMode(WaterBillingMode.METERED);
        source.setInternetFee(new BigDecimal("100000"));
        source.setGarbageFee(BigDecimal.ZERO);
        source.setServiceFee(new BigDecimal("50000"));
        source.setPaymentDayOfMonth(5);
        source.setTerms("Original terms");
        source.setStatus(ContractStatus.ACTIVE);
    }

    @Test
    void renewalCreatesAdjacentDraftAndPreservesActiveSource() {
        when(contracts.findById(50L)).thenReturn(Optional.of(source));
        when(contracts.findOverlappingContracts(eq(30L), anyCollection(), any(), any(), isNull()))
                .thenReturn(List.of());
        when(contracts.save(any())).thenAnswer(invocation -> {
            Contract saved = invocation.getArgument(0);
            saved.setId(51L);
            return saved;
        });

        Contract draft = service.createRenewalDraft(10L, 50L);

        assertEquals(ContractStatus.DRAFT, draft.getStatus());
        assertEquals(LocalDate.of(2027, 1, 1), draft.getStartDate());
        assertEquals(LocalDate.of(2027, 12, 31), draft.getEndDate());
        assertEquals(source.getMonthlyRent(), draft.getMonthlyRent());
        assertEquals(source.getTerms(), draft.getTerms());
        assertNull(draft.getDocumentUrl());
        assertEquals(ContractStatus.ACTIVE, source.getStatus());
        assertEquals(LocalDate.of(2026, 12, 31), source.getEndDate());
    }

    @Test
    void renewalDraftIsNotCreatedWhenNewPeriodConflicts() {
        when(contracts.findById(50L)).thenReturn(Optional.of(source));
        when(contracts.findOverlappingContracts(eq(30L), anyCollection(), any(), any(), isNull()))
                .thenReturn(List.of(new Contract()));

        assertThrows(RuntimeException.class, () -> service.createRenewalDraft(10L, 50L));
        verify(contracts, never()).save(any());
        assertEquals(ContractStatus.ACTIVE, source.getStatus());
    }

    @Test
    void renewalDraftRequiresOwningLandlordAndActiveSource() {
        when(contracts.findById(50L)).thenReturn(Optional.of(source));
        assertThrows(RuntimeException.class, () -> service.createRenewalDraft(99L, 50L));

        source.setStatus(ContractStatus.EXPIRED);
        assertThrows(RuntimeException.class, () -> service.createRenewalDraft(10L, 50L));
        verify(contracts, never()).save(any());
    }
}
