package com.roomcare.backend;

import com.roomcare.backend.dto.admin.AdminBroadcastRequest;
import com.roomcare.backend.dto.admin.AdminCreateAccountRequest;
import com.roomcare.backend.dto.dashboard.LandlordDashboardResponse;
import com.roomcare.backend.dto.debt.DebtExportResponse;
import com.roomcare.backend.dto.debt.DebtSummaryResponse;
import com.roomcare.backend.dto.debt.RemindDebtRequest;
import com.roomcare.backend.dto.debt.RemindDebtResponse;
import com.roomcare.backend.dto.gueststay.CreateGuestStayRequest;
import com.roomcare.backend.dto.gueststay.GuestStayResponse;
import com.roomcare.backend.dto.health.HealthScoreOverviewResponse;
import com.roomcare.backend.dto.health.RoomHealthScoreResponse;
import com.roomcare.backend.dto.tenant.TenantDashboardResponse;
import com.roomcare.backend.dto.tenant.TenantDebtResponse;
import com.roomcare.backend.dto.tenant.TenantPaymentInfoResponse;
import com.roomcare.backend.entity.AdminBroadcast;
import com.roomcare.backend.entity.BookingRequest;
import com.roomcare.backend.entity.Contract;
import com.roomcare.backend.entity.ContractStatus;
import com.roomcare.backend.entity.GuestStay;
import com.roomcare.backend.entity.Incident;
import com.roomcare.backend.entity.Invoice;
import com.roomcare.backend.entity.InvoiceStatus;
import com.roomcare.backend.entity.Property;
import com.roomcare.backend.entity.Role;
import com.roomcare.backend.entity.Room;
import com.roomcare.backend.entity.RoomStatus;
import com.roomcare.backend.entity.Tenant;
import com.roomcare.backend.entity.User;
import com.roomcare.backend.entity.UtilityRecord;
import com.roomcare.backend.repository.AdminBroadcastRepository;
import com.roomcare.backend.repository.BookingRequestRepository;
import com.roomcare.backend.repository.ContractRepository;
import com.roomcare.backend.repository.GuestStayRepository;
import com.roomcare.backend.repository.IncidentRepository;
import com.roomcare.backend.repository.InvoiceRepository;
import com.roomcare.backend.repository.PaymentRepository;
import com.roomcare.backend.repository.PropertyRepository;
import com.roomcare.backend.repository.RoomRepository;
import com.roomcare.backend.repository.RoommateRepository;
import com.roomcare.backend.repository.TenantRepository;
import com.roomcare.backend.repository.UserRepository;
import com.roomcare.backend.repository.UtilityRecordRepository;
import com.roomcare.backend.security.JwtUtil;
import com.roomcare.backend.service.AdminService;
import com.roomcare.backend.service.DashboardService;
import com.roomcare.backend.service.DebtService;
import com.roomcare.backend.service.GuestStayService;
import com.roomcare.backend.service.ImageService;
import com.roomcare.backend.service.ImageStorage;
import com.roomcare.backend.repository.UploadedImageRepository;
import com.roomcare.backend.entity.UploadedImage;
import com.roomcare.backend.service.HealthScoreService;
import com.roomcare.backend.service.NotificationService;
import com.roomcare.backend.service.TenantPortalProvider;
import com.roomcare.backend.service.TenantPortalProviderImpl;
import com.roomcare.backend.service.TenantPortalService;
import com.roomcare.backend.service.UserProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RoomCareCompleteE2ETest {
    private final UploadedImageRepository uploadedImages = mock(UploadedImageRepository.class);
    private final ImageStorage storage = mock(ImageStorage.class);
    private final ImageService images = new ImageService(uploadedImages, storage);

    private User adminUser;
    private User landlord;
    private User tenantUser;
    private Property property;
    private Room roomOccupiedGood;
    private Room roomOccupiedRisk;
    private Room roomVacant;
    private Room roomMaintenance;
    private Tenant tenant;
    private Contract activeContract;
    private Invoice unpaidOverdueInvoice;
    private Invoice paidInvoice;
    private UtilityRecord utilityRecord;

    private InvoiceRepository invoiceRepository;
    private PaymentRepository paymentRepository;
    private RoomRepository roomRepository;
    private TenantRepository tenantRepository;
    private PropertyRepository propertyRepository;
    private UserRepository userRepository;
    private UtilityRecordRepository utilityRecordRepository;
    private IncidentRepository incidentRepository;
    private BookingRequestRepository bookingRequestRepository;
    private ContractRepository contractRepository;
    private RoommateRepository roommateRepository;
    private GuestStayRepository guestStayRepository;
    private AdminBroadcastRepository broadcastRepository;
    private NotificationService notificationService;

    private HealthScoreService healthScoreService;
    private DebtService debtService;
    private DashboardService dashboardService;
    private TenantPortalProviderImpl tenantPortalProvider;
    private TenantPortalService tenantPortalService;
    private GuestStayService guestStayService;
    private AdminService adminService;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setFullName("Quản trị viên");
        adminUser.setEmail("admin@roomcare.vn");
        adminUser.setRole(Role.ADMIN);
        adminUser.setIsActive(true);

        landlord = new User();
        landlord.setId(2L);
        landlord.setFullName("Chủ nhà A");
        landlord.setEmail("landlord@roomcare.vn");
        landlord.setPhone("0901111222");
        landlord.setRole(Role.LANDLORD);
        landlord.setIsActive(true);

        tenantUser = new User();
        tenantUser.setId(3L);
        tenantUser.setFullName("Người thuê B");
        tenantUser.setEmail("tenant@roomcare.vn");
        tenantUser.setPhone("0903333444");
        tenantUser.setRole(Role.TENANT);
        tenantUser.setIsActive(true);

        property = new Property();
        property.setId(10L);
        property.setName("Nhà trọ An Phúc");
        property.setAddress("123 Nguyễn Văn Cừ, Q5");
        property.setLandlord(landlord);

        roomOccupiedGood = new Room();
        roomOccupiedGood.setId(101L);
        roomOccupiedGood.setRoomCode("P.101");
        roomOccupiedGood.setProperty(property);
        roomOccupiedGood.setStatus(RoomStatus.OCCUPIED);
        roomOccupiedGood.setRentPrice(new BigDecimal("3500000"));
        roomOccupiedGood.setDeposit(new BigDecimal("3500000"));
        roomOccupiedGood.setCapacity(2);

        roomOccupiedRisk = new Room();
        roomOccupiedRisk.setId(102L);
        roomOccupiedRisk.setRoomCode("P.305");
        roomOccupiedRisk.setProperty(property);
        roomOccupiedRisk.setStatus(RoomStatus.OCCUPIED);
        roomOccupiedRisk.setRentPrice(new BigDecimal("3800000"));
        roomOccupiedRisk.setDeposit(new BigDecimal("7600000"));
        roomOccupiedRisk.setCapacity(2);

        roomVacant = new Room();
        roomVacant.setId(103L);
        roomVacant.setRoomCode("P.402");
        roomVacant.setProperty(property);
        roomVacant.setStatus(RoomStatus.VACANT);
        roomVacant.setRentPrice(new BigDecimal("3200000"));
        roomVacant.setDeposit(new BigDecimal("3200000"));

        roomMaintenance = new Room();
        roomMaintenance.setId(104L);
        roomMaintenance.setRoomCode("P.405");
        roomMaintenance.setProperty(property);
        roomMaintenance.setStatus(RoomStatus.MAINTENANCE);
        roomMaintenance.setRentPrice(new BigDecimal("3000000"));
        roomMaintenance.setDeposit(new BigDecimal("3000000"));

        tenant = new Tenant();
        tenant.setId(20L);
        tenant.setLandlord(landlord);
        tenant.setProperty(property);
        tenant.setUser(tenantUser);
        tenant.setFullName("Người thuê B");
        tenant.setPhone("0903333444");

        activeContract = new Contract();
        activeContract.setId(30L);
        activeContract.setContractCode("HD-305");
        activeContract.setLandlord(landlord);
        activeContract.setProperty(property);
        activeContract.setRoom(roomOccupiedRisk);
        activeContract.setTenant(tenant);
        activeContract.setStartDate(LocalDate.now().minusMonths(4));
        activeContract.setEndDate(LocalDate.now().plusDays(15));
        activeContract.setMonthlyRent(new BigDecimal("3800000"));
        activeContract.setDepositAmount(new BigDecimal("7600000"));
        activeContract.setStatus(ContractStatus.ACTIVE);

        String currMonth = YearMonth.now().toString();
        unpaidOverdueInvoice = new Invoice();
        unpaidOverdueInvoice.setId(40L);
        unpaidOverdueInvoice.setInvoiceCode("INV-305-OVER");
        unpaidOverdueInvoice.setLandlord(landlord);
        unpaidOverdueInvoice.setProperty(property);
        unpaidOverdueInvoice.setRoom(roomOccupiedRisk);
        unpaidOverdueInvoice.setTenant(tenant);
        unpaidOverdueInvoice.setContract(activeContract);
        unpaidOverdueInvoice.setBillingMonth(currMonth);
        unpaidOverdueInvoice.setRoomRent(new BigDecimal("3800000"));
        unpaidOverdueInvoice.setElectricityAmount(new BigDecimal("350000"));
        unpaidOverdueInvoice.setWaterAmount(new BigDecimal("150000"));
        unpaidOverdueInvoice.setInternetAmount(new BigDecimal("100000"));
        unpaidOverdueInvoice.setServiceAmount(new BigDecimal("50000"));
        unpaidOverdueInvoice.setOtherFees(BigDecimal.ZERO);
        unpaidOverdueInvoice.setPreviousDebt(new BigDecimal("500000"));
        unpaidOverdueInvoice.setDiscountAmount(BigDecimal.ZERO);
        unpaidOverdueInvoice.setTotalAmount(new BigDecimal("4950000"));
        unpaidOverdueInvoice.setPaidAmount(BigDecimal.ZERO);
        unpaidOverdueInvoice.setRemainingAmount(new BigDecimal("4950000"));
        unpaidOverdueInvoice.setDueDate(LocalDate.now().minusDays(6));
        unpaidOverdueInvoice.setStatus(InvoiceStatus.OVERDUE);
        unpaidOverdueInvoice.setCreatedAt(LocalDateTime.now().minusDays(10));

        paidInvoice = new Invoice();
        paidInvoice.setId(41L);
        paidInvoice.setInvoiceCode("INV-101-PAID");
        paidInvoice.setLandlord(landlord);
        paidInvoice.setProperty(property);
        paidInvoice.setRoom(roomOccupiedGood);
        paidInvoice.setBillingMonth(currMonth);
        paidInvoice.setRoomRent(new BigDecimal("3500000"));
        paidInvoice.setTotalAmount(new BigDecimal("3500000"));
        paidInvoice.setPaidAmount(new BigDecimal("3500000"));
        paidInvoice.setRemainingAmount(BigDecimal.ZERO);
        paidInvoice.setDueDate(LocalDate.now().minusDays(2));
        paidInvoice.setStatus(InvoiceStatus.PAID);
        paidInvoice.setCreatedAt(LocalDateTime.now().minusDays(8));

        utilityRecord = new UtilityRecord();
        utilityRecord.setId(50L);
        utilityRecord.setRoom(roomOccupiedRisk);
        utilityRecord.setBillingMonth(currMonth);
        utilityRecord.setPrevElectricIndex(new BigDecimal("100"));
        utilityRecord.setCurrElectricIndex(new BigDecimal("200"));
        utilityRecord.setElectricUsage(new BigDecimal("100"));
        utilityRecord.setElectricUnitPrice(new BigDecimal("3500"));
        utilityRecord.setElectricityAmount(new BigDecimal("350000"));
        utilityRecord.setPrevWaterIndex(new BigDecimal("10"));
        utilityRecord.setCurrWaterIndex(new BigDecimal("20"));
        utilityRecord.setWaterUsage(new BigDecimal("10"));
        utilityRecord.setWaterUnitPrice(new BigDecimal("15000"));
        utilityRecord.setWaterAmount(new BigDecimal("150000"));
        utilityRecord.setInternetFee(new BigDecimal("100000"));
        utilityRecord.setServiceFee(new BigDecimal("50000"));
        utilityRecord.setTotalUtilityAmount(new BigDecimal("650000"));

        invoiceRepository = mock(InvoiceRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        roomRepository = mock(RoomRepository.class);
        tenantRepository = mock(TenantRepository.class);
        propertyRepository = mock(PropertyRepository.class);
        userRepository = mock(UserRepository.class);
        utilityRecordRepository = mock(UtilityRecordRepository.class);
        incidentRepository = mock(IncidentRepository.class);
        bookingRequestRepository = mock(BookingRequestRepository.class);
        contractRepository = mock(ContractRepository.class);
        roommateRepository = mock(RoommateRepository.class);
        guestStayRepository = mock(GuestStayRepository.class);
        broadcastRepository = mock(AdminBroadcastRepository.class);
        notificationService = mock(NotificationService.class);

        when(propertyRepository.findByLandlordId(eq(landlord.getId()), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(property)));
        when(roomRepository.findByLandlordId(eq(landlord.getId()), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(roomOccupiedGood, roomOccupiedRisk, roomVacant, roomMaintenance)));
        when(roomRepository.findById(roomOccupiedRisk.getId()))
                .thenReturn(Optional.of(roomOccupiedRisk));
        when(roomRepository.existsByIdAndLandlordId(roomOccupiedRisk.getId(), landlord.getId()))
                .thenReturn(true);

        when(invoiceRepository.findAllByLandlordWithDetails(landlord.getId()))
                .thenReturn(List.of(unpaidOverdueInvoice, paidInvoice));
        when(invoiceRepository.findByRoomIdOrderByBillingMonthDesc(roomOccupiedRisk.getId()))
                .thenReturn(List.of(unpaidOverdueInvoice));
        when(invoiceRepository.findByRoomIdOrderByBillingMonthDesc(roomOccupiedGood.getId()))
                .thenReturn(List.of(paidInvoice));
        when(invoiceRepository.findByLandlordIdAndRemainingAmountGreaterThanOrderByDueDateAsc(landlord.getId(), BigDecimal.ZERO))
                .thenReturn(List.of(unpaidOverdueInvoice));
        when(invoiceRepository.findByTenantIdOrderByBillingMonthDescCreatedAtDesc(tenant.getId()))
                .thenReturn(List.of(unpaidOverdueInvoice));
        when(invoiceRepository.findByTenantIdAndRemainingAmountGreaterThanOrderByDueDateAsc(tenant.getId(), BigDecimal.ZERO))
                .thenReturn(List.of(unpaidOverdueInvoice));
        when(invoiceRepository.findById(unpaidOverdueInvoice.getId()))
                .thenReturn(Optional.of(unpaidOverdueInvoice));

        Incident openIncident = new Incident();
        openIncident.setId(60L);
        openIncident.setRoom(roomOccupiedRisk);
        openIncident.setTitle("Hỏng vòi sen");
        openIncident.setType(Incident.Type.WATER);
        openIncident.setPriority(Incident.Priority.URGENT);
        openIncident.setStatus(Incident.Status.RECEIVED);
        openIncident.setCreatedAt(LocalDateTime.now().minusDays(2));
        when(incidentRepository.findByRoomIdOrderByCreatedAtDesc(roomOccupiedRisk.getId()))
                .thenReturn(List.of(openIncident));
        when(incidentRepository.findByRoomIdOrderByCreatedAtDesc(roomOccupiedGood.getId()))
                .thenReturn(List.of());

        when(utilityRecordRepository.findByRoomIdOrderByBillingMonthDesc(roomOccupiedRisk.getId()))
                .thenReturn(List.of(utilityRecord));
        when(utilityRecordRepository.findByRoomIdOrderByBillingMonthDesc(roomOccupiedGood.getId()))
                .thenReturn(List.of());
        when(bookingRequestRepository.countByLandlordIdAndStatus(landlord.getId(), BookingRequest.Status.PENDING))
                .thenReturn(0L);
        when(contractRepository.findFirstByRoomIdAndStatusInOrderByActivatedAtDescCreatedAtDesc(eq(roomOccupiedRisk.getId()), any()))
                .thenReturn(Optional.of(activeContract));
        when(contractRepository.findFirstByTenantIdAndStatusInOrderByActivatedAtDescCreatedAtDesc(any(), any()))
                .thenReturn(Optional.of(activeContract));
        when(paymentRepository.findByLandlordIdOrderByPaidAtDesc(landlord.getId()))
                .thenReturn(List.of());
        when(paymentRepository.findByInvoiceIdOrderByPaidAtDesc(any()))
                .thenReturn(List.of());
        when(roommateRepository.findByContractIdOrderByCreatedAtAsc(activeContract.getId()))
                .thenReturn(List.of());
        when(tenantRepository.findByUserId(tenantUser.getId())).thenReturn(Optional.of(tenant));
        when(tenantRepository.findById(tenant.getId())).thenReturn(Optional.of(tenant));

        healthScoreService = new HealthScoreService(
                roomRepository, invoiceRepository, utilityRecordRepository, incidentRepository, bookingRequestRepository
        );
        ReflectionTestUtils.setField(healthScoreService, "contractRepository", contractRepository);

        debtService = new DebtService(invoiceRepository, paymentRepository, tenantRepository);
        ReflectionTestUtils.setField(debtService, "notificationService", notificationService);

        dashboardService = new DashboardService(
                propertyRepository, roomRepository, invoiceRepository, healthScoreService, bookingRequestRepository
        );

        tenantPortalProvider = new TenantPortalProviderImpl(
                invoiceRepository, paymentRepository, roomRepository, bookingRequestRepository, notificationService, images
        );
        ReflectionTestUtils.setField(tenantPortalProvider, "contractRepository", contractRepository);
        ReflectionTestUtils.setField(tenantPortalProvider, "roommateRepository", roommateRepository);
        ReflectionTestUtils.setField(tenantPortalProvider, "utilityRecordRepository", utilityRecordRepository);

        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean("tenantPortalProvider", tenantPortalProvider);
        ObjectProvider<TenantPortalProvider> provider = beanFactory.getBeanProvider(TenantPortalProvider.class);
        tenantPortalService = new TenantPortalService(tenantRepository, notificationService, provider);

        guestStayService = new GuestStayService(
                guestStayRepository, tenantRepository, notificationService, invoiceRepository, bookingRequestRepository, roomRepository, images
        );

        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(any())).thenReturn("encoded-pw");
        adminService = new AdminService(
                userRepository, propertyRepository, roomRepository, tenantRepository,
                contractRepository, incidentRepository, broadcastRepository, notificationService,
                mock(UserProfileService.class), encoder, mock(JwtUtil.class)
        );
    }

    @Test
    void landlordHealthScoreAndDashboard_excludeVacantAndMaintenanceRoomsAndReturnSixMonthTrend() {
        HealthScoreOverviewResponse overview = healthScoreService.getAllRoomHealthScores(landlord.getId(), null, null, null);
        assertEquals(4, overview.getTotalRooms());
        assertEquals(2, overview.getOccupiedRoomsCount());
        assertEquals(1, overview.getVacantRoomsCount());
        assertEquals(1, overview.getMaintenanceRoomsCount());
        assertEquals(2, overview.getRoomScores().size());
        assertEquals("P.305", overview.getRoomScores().get(0).getRoomCode());

        RoomHealthScoreResponse detail = healthScoreService.getRoomHealthScore(landlord.getId(), roomOccupiedRisk.getId(), null);
        assertTrue(detail.getTotalScore() < 80);
        assertEquals(6, detail.getMonthlyTrend().size());
        assertEquals(3, detail.getSummaryFactors().size());
        assertFalse(detail.getSuggestedActions().isEmpty());

        LandlordDashboardResponse dash = dashboardService.getLandlordDashboard(landlord.getId());
        assertEquals(4, dash.getTotalRooms());
        assertEquals(2, dash.getOccupiedRooms());
        assertEquals(1, dash.getVacantRooms());
        assertEquals(1, dash.getMaintenanceRooms());
        assertEquals(50.0, dash.getOccupancyRate());
        assertEquals(new BigDecimal("4950000"), dash.getTotalDebt());
        assertEquals(1, dash.getOverdueInvoiceCount());
    }

    @Test
    void landlordDebtRemindAndExport_calculateKpisDispatchNotificationsAndExportCsv() {
        DebtSummaryResponse summary = debtService.getDebts(landlord.getId(), null, null, null, null, null);
        assertEquals(new BigDecimal("4950000"), summary.getTotalDebtAmount());
        assertEquals(new BigDecimal("4950000"), summary.getOverdueDebtAmount());
        assertEquals(1, summary.getOverdueTenantCount());
        assertEquals(new BigDecimal("3500000"), summary.getCollectedThisMonthAmount());

        RemindDebtResponse remind = debtService.sendDebtReminders(landlord.getId(), new RemindDebtRequest(List.of(tenant.getId()), null));
        assertEquals(1, remind.notifiedCount());
        verify(notificationService, times(1)).createNotification(eq(tenantUser), any(), any(), any(), any());

        DebtExportResponse export = debtService.exportDebtReport(landlord.getId(), null, null, null, null);
        assertTrue(export.filename().endsWith(".csv"));
        assertTrue(export.csvContent().contains("P.305"));
        assertTrue(export.csvContent().contains("4950000"));
    }

    @Test
    void tenantPortalAndGuestStay_vietQrNeverAutoMarksPaidAndStoresImages() {
        TenantDashboardResponse dash = tenantPortalService.dashboard(tenantUser);
        assertEquals("P.305", dash.roomCode());
        assertEquals(new BigDecimal("3800000"), dash.roomRent());
        assertEquals(new BigDecimal("650000"), dash.utilityAndServiceAmount());
        assertEquals(new BigDecimal("500000"), dash.previousDebt());
        assertEquals(new BigDecimal("4950000"), dash.totalDebt());

        TenantPaymentInfoResponse payInfo = tenantPortalProvider.paymentInfo(tenant, unpaidOverdueInvoice.getId()).orElseThrow();
        assertTrue(payInfo.qrPayload().startsWith("000201"));
        assertEquals(InvoiceStatus.OVERDUE, unpaidOverdueInvoice.getStatus());

        TenantDebtResponse debt = tenantPortalService.debt(tenantUser);
        assertEquals(new BigDecimal("4950000"), debt.totalDebt());
        assertEquals(new BigDecimal("3800000"), debt.roomRentDebt());
        assertEquals(new BigDecimal("650000"), debt.utilityServiceDebt());
        assertEquals(new BigDecimal("500000"), debt.previousDebt());

        when(guestStayRepository.saveAndFlush(any())).thenAnswer(inv -> {
            GuestStay gs = inv.getArgument(0);
            gs.setId(99L);
            return gs;
        });
        var front = new UploadedImage(tenantUser.getId(), UploadedImage.Purpose.GUEST_FRONT, "image/jpeg");
        var back = new UploadedImage(tenantUser.getId(), UploadedImage.Purpose.GUEST_BACK, "image/jpeg");
        when(uploadedImages.lockById(front.getId())).thenReturn(Optional.of(front));
        when(uploadedImages.lockById(back.getId())).thenReturn(Optional.of(back));
        when(storage.read(any())).thenReturn(mock(org.springframework.core.io.Resource.class));
        GuestStayResponse gs = guestStayService.create(tenantUser, new CreateGuestStayRequest(
                "Trần Văn Khách",
                "079200001234",
                LocalDate.of(1998, 5, 10),
                "Nam",
                "0909888777",
                GuestStay.Relationship.FRIEND,
                LocalDateTime.now().plusHours(1),
                LocalDateTime.now().plusDays(1),
                "Bạn đến thăm",
                true,
                true,
                front.url(),
                back.url()
        ));
        assertEquals(front.url(), gs.frontImageUrl());
        assertEquals(back.url(), gs.backImageUrl());
    }

    @Test
    void adminBroadcastAndCreateAccount_sentBroadcastIsLockedAndAccountNoteReturnsCredentials() {
        AdminBroadcast sent = new AdminBroadcast();
        sent.setId(77L);
        sent.setTitle("Đã phát hành");
        sent.setContent("Nội dung");
        sent.setTargetAudience(AdminBroadcast.Audience.ALL);
        sent.setStatus(AdminBroadcast.Status.SENT);
        when(broadcastRepository.findById(77L)).thenReturn(Optional.of(sent));

        assertThrows(RuntimeException.class, () ->
                adminService.updateBroadcast(77L, new AdminBroadcastRequest("Sửa lại", "Mới", "TENANT"))
        );

        when(userRepository.existsByEmailIgnoreCase("newlandlord@roomcare.vn")).thenReturn(false);
        when(userRepository.save(any())).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(88L);
            return u;
        });
        var acc = adminService.createAccount(new AdminCreateAccountRequest(
                "Chủ trọ Mới", "newlandlord@roomcare.vn", "0905556667",
                "LANDLORD", true, null, null, null, null
        ));
        assertTrue(acc.noteMessage() != null && acc.noteMessage().contains("mật khẩu tạm:"));
    }
}
