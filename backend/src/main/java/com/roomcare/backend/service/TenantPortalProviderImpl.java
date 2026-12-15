package com.roomcare.backend.service;

import com.roomcare.backend.dto.debt.DebtHistoryItemResponse;
import com.roomcare.backend.dto.roommate.RoommateResponse;
import com.roomcare.backend.dto.tenant.MyContractResponse;
import com.roomcare.backend.dto.tenant.MyRoomResponse;
import com.roomcare.backend.dto.tenant.SubmitPaymentProofRequest;
import com.roomcare.backend.dto.tenant.TenantDebtResponse;
import com.roomcare.backend.dto.tenant.TenantInvoiceResponse;
import com.roomcare.backend.dto.tenant.TenantPaymentInfoResponse;
import com.roomcare.backend.dto.tenant.TenantPaymentResponse;
import com.roomcare.backend.dto.utility.UtilityRecordResponse;
import com.roomcare.backend.entity.BookingRequest;
import com.roomcare.backend.entity.Contract;
import com.roomcare.backend.entity.ContractStatus;
import com.roomcare.backend.entity.Invoice;
import com.roomcare.backend.entity.InvoiceStatus;
import com.roomcare.backend.entity.UploadedImage;
import com.roomcare.backend.entity.NotificationType;
import com.roomcare.backend.entity.Payment;
import com.roomcare.backend.entity.Room;
import com.roomcare.backend.entity.RoomStatus;
import com.roomcare.backend.entity.Roommate;
import com.roomcare.backend.entity.Tenant;
import com.roomcare.backend.entity.UtilityRecord;
import com.roomcare.backend.repository.BookingRequestRepository;
import com.roomcare.backend.repository.ContractRepository;
import com.roomcare.backend.repository.InvoiceRepository;
import com.roomcare.backend.repository.PaymentRepository;
import com.roomcare.backend.repository.RoomRepository;
import com.roomcare.backend.repository.RoommateRepository;
import com.roomcare.backend.repository.UtilityRecordRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TenantPortalProviderImpl implements TenantPortalProvider {

    private static final String DEFAULT_BANK_NAME = "Vietcombank (CN TP.HCM)";
    private static final String DEFAULT_BANK_ACCOUNT = "1029384756";

    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final RoomRepository roomRepository;
    private final BookingRequestRepository bookingRequestRepository;
    private final NotificationService notificationService;
    private final ImageService images;

    @Autowired(required = false)
    private ContractRepository contractRepository;

    @Autowired(required = false)
    private RoommateRepository roommateRepository;

    @Autowired(required = false)
    private UtilityRecordRepository utilityRecordRepository;

    @Override
    public Optional<MyRoomResponse> room(Tenant tenant) {
        Optional<Contract> primaryContract = findPrimaryContractForTenant(tenant);
        Optional<Room> roomOpt = primaryContract.map(Contract::getRoom).or(() -> findActiveRoom(tenant));
        return roomOpt.map(room -> {
            List<String> amenities = room.getAmenities() == null || room.getAmenities().isBlank()
                    ? List.of()
                    : Arrays.stream(room.getAmenities().split(","))
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.toList());
            String fullAddress = room.getProperty().getName() + " - " + room.getProperty().getAddress();
            int healthScore = room.getHealthScore() != null ? room.getHealthScore() : 100;

            Contract c = primaryContract.orElse(null);
            List<String> roommates = (c != null && roommateRepository != null)
                    ? roommateRepository.findByContractIdOrderByCreatedAtAsc(c.getId())
                    .stream()
                    .map(rm -> rm.getRelationship() != null && !rm.getRelationship().isBlank()
                            ? rm.getFullName() + " (" + rm.getRelationship() + ")"
                            : rm.getFullName())
                    .collect(Collectors.toList())
                    : List.of();
            int currentOccupants = 1 + roommates.size();

            BigDecimal rentPrice = c != null && c.getMonthlyRent() != null ? c.getMonthlyRent() : room.getRentPrice();
            BigDecimal deposit = c != null && c.getDepositAmount() != null ? c.getDepositAmount() : room.getDeposit();
            BigDecimal elecPrice = c != null && c.getElectricityUnitPrice() != null ? c.getElectricityUnitPrice() : room.getElectricityPrice();
            BigDecimal waterPrice = c != null && c.getWaterUnitPrice() != null ? c.getWaterUnitPrice() : room.getWaterPrice();
            BigDecimal internetFee = c != null && c.getInternetFee() != null ? c.getInternetFee() : room.getInternetFee();
            BigDecimal serviceFee = c != null && c.getServiceFee() != null ? c.getServiceFee() : room.getServiceFee();

            Optional<Invoice> latestInvoiceOpt = invoiceRepository
                    .findByTenantIdOrderByBillingMonthDescCreatedAtDesc(tenant.getId())
                    .stream()
                    .filter(this::isVisibleToTenant)
                    .findFirst();

            return new MyRoomResponse(
                    room.getRoomCode(),
                    fullAddress,
                    rentPrice,
                    amenities,
                    tenant.getLandlord().getFullName(),
                    tenant.getLandlord().getPhone(),
                    healthScore,
                    room.getId(),
                    room.getProperty().getId(),
                    room.getFloor(),
                    room.getArea(),
                    deposit,
                    elecPrice,
                    waterPrice,
                    internetFee,
                    serviceFee,
                    room.getCapacity(),
                    currentOccupants,
                    room.getStatus() != null ? room.getStatus().name() : null,
                    room.getDescription(),
                    c != null ? c.getId() : null,
                    c != null ? c.getContractCode() : null,
                    c != null && c.getStatus() != null ? c.getStatus().name() : null,
                    c != null ? c.getStartDate() : null,
                    c != null ? c.getEndDate() : null,
                    c != null ? c.getPaymentDayOfMonth() : null,
                    tenant.getFullName(),
                    roommates,
                    latestInvoiceOpt.map(Invoice::getBillingMonth).orElse(null),
                    latestInvoiceOpt.map(Invoice::getTotalAmount).orElse(null),
                    latestInvoiceOpt.map(inv -> {
                        if (inv.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0
                                && inv.getDueDate() != null
                                && inv.getDueDate().isBefore(LocalDate.now())) {
                            return "OVERDUE";
                        }
                        return inv.getStatus().name();
                    }).orElse(null)
            );
        });
    }

    @Override
    public Optional<MyContractResponse> contract(Tenant tenant) {
        Optional<Contract> contractOpt = findPrimaryContractForTenant(tenant);
        if (contractOpt.isPresent()) {
            Contract c = contractOpt.get();
            List<RoommateResponse> roommates = roommateRepository != null
                    ? roommateRepository.findByContractIdOrderByCreatedAtAsc(c.getId())
                    .stream().map(RoommateService::toResponse).collect(Collectors.toList())
                    : List.of();
            return Optional.of(new MyContractResponse(
                    c.getId(),
                    c.getStatus().name(),
                    c.getStartDate(),
                    c.getEndDate(),
                    c.getMonthlyRent(),
                    c.getDepositAmount(),
                    c.getTerms(),
                    c.getContractCode(),
                    c.getRoom().getRoomCode(),
                    c.getProperty().getName(),
                    c.getProperty().getAddress(),
                    c.getLandlord().getFullName(),
                    c.getLandlord().getPhone(),
                    c.getElectricityUnitPrice(),
                    c.getWaterUnitPrice(),
                    c.getWaterBillingMode() != null ? c.getWaterBillingMode().name() : "METERED",
                    c.getInternetFee(),
                    c.getGarbageFee(),
                    c.getServiceFee(),
                    c.getPaymentDayOfMonth(),
                    c.getDocumentUrl(),
                    c.getSignedAt(),
                    roommates
            ));
        }

        return findActiveRoom(tenant).map(room -> {
            LocalDate startDate = tenant.getCreatedAt() != null
                    ? tenant.getCreatedAt().toLocalDate().withDayOfMonth(1)
                    : LocalDate.now().withDayOfMonth(1);
            LocalDate endDate = startDate.plusYears(1).minusDays(1);
            if (!endDate.isAfter(LocalDate.now())) {
                endDate = LocalDate.now().plusMonths(3);
            }
            String terms = "Hợp đồng thuê phòng " + room.getRoomCode() + " tại " + room.getProperty().getName()
                    + ". Thanh toán tiền phòng và điện nước định kỳ hàng tháng trước ngày hạn thanh toán. "
                    + "Giữ gìn vệ sinh chung, tài sản phòng và tuân thủ nội quy khu trọ.";
            return new MyContractResponse(
                    room.getId(),
                    "ACTIVE",
                    startDate,
                    endDate,
                    room.getRentPrice(),
                    room.getDeposit(),
                    terms,
                    null,
                    room.getRoomCode(),
                    room.getProperty().getName(),
                    room.getProperty().getAddress(),
                    tenant.getLandlord().getFullName(),
                    tenant.getLandlord().getPhone(),
                    room.getElectricityPrice(),
                    room.getWaterPrice(),
                    "METERED",
                    room.getInternetFee(),
                    BigDecimal.ZERO,
                    room.getServiceFee(),
                    5,
                    null,
                    null,
                    List.of()
            );
        });
    }

    @Override
    public boolean requestRenewal(Tenant tenant, Long contractId) {
        if (contractId == null) {
            return false;
        }
        Optional<Contract> contractOpt = findPrimaryContractForTenant(tenant);
        if (contractOpt.isPresent()) {
            Contract contract = contractOpt.get();
            if (!Objects.equals(contract.getId(), contractId)
                    && !Objects.equals(contract.getRoom().getId(), contractId)) {
                return false;
            }
            notificationService.createNotification(
                    tenant.getLandlord(),
                    NotificationType.CONTRACT,
                    "Yêu cầu gia hạn hợp đồng",
                    "Người thuê " + tenant.getFullName() + " (HĐ " + contract.getContractCode()
                            + " - Phòng " + contract.getRoom().getRoomCode() + ") đã gửi yêu cầu gia hạn hợp đồng.",
                    contract.getId()
            );
            return true;
        }

        Optional<Room> roomOpt = findActiveRoom(tenant);
        if (roomOpt.isEmpty()) {
            return false;
        }
        Room room = roomOpt.get();
        if (!contractId.equals(room.getId()) && !contractId.equals(tenant.getId())) {
            return false;
        }
        notificationService.createNotification(
                tenant.getLandlord(),
                NotificationType.CONTRACT,
                "Yêu cầu gia hạn hợp đồng",
                "Người thuê " + tenant.getFullName() + " (Phòng " + room.getRoomCode()
                        + ") đã gửi yêu cầu gia hạn hợp đồng.",
                room.getId()
        );
        return true;
    }

    @Override
    public Page<TenantInvoiceResponse> invoices(Tenant tenant, String month, String status, Pageable pageable) {
        String normalizedMonth = month != null && !month.isBlank() ? month.trim() : null;
        String normalizedStatus = status != null && !status.isBlank() ? status.trim().toUpperCase() : null;
        List<TenantInvoiceResponse> filtered = invoiceRepository
                .findByTenantIdOrderByBillingMonthDescCreatedAtDesc(tenant.getId())
                .stream()
                .filter(inv -> isVisibleToTenant(inv))
                .map(this::mapInvoice)
                .filter(inv -> normalizedMonth == null || inv.billingMonth().equals(normalizedMonth))
                .filter(inv -> normalizedStatus == null || inv.status().equals(normalizedStatus))
                .collect(Collectors.toList());
        return paginate(filtered, pageable);
    }

    @Override
    public Optional<TenantInvoiceResponse> invoice(Tenant tenant, Long invoiceId) {
        if (invoiceId == null) {
            return Optional.empty();
        }
        return invoiceRepository.findById(invoiceId)
                .filter(inv -> inv.getTenant() != null && inv.getTenant().getId().equals(tenant.getId()))
                .filter(this::isVisibleToTenant)
                .map(this::mapInvoice);
    }

    @Override
    public Optional<TenantPaymentInfoResponse> paymentInfo(Tenant tenant, Long invoiceId) {
        return invoice(tenant, invoiceId)
                .filter(inv -> inv.remainingAmount().compareTo(BigDecimal.ZERO) > 0)
                .map(inv -> {
                    String transferContent = "ROOMCARE " + inv.invoiceCode();
                    String payload = buildVietQrPayload(
                            "970436", // Vietcombank BIN
                            DEFAULT_BANK_ACCOUNT,
                            inv.remainingAmount(),
                            transferContent
                    );
                    return new TenantPaymentInfoResponse(
                            DEFAULT_BANK_NAME,
                            DEFAULT_BANK_ACCOUNT,
                            inv.remainingAmount(),
                            transferContent,
                            payload
                    );
                });
    }

    private String buildVietQrPayload(String bankBin, String accountNo, BigDecimal amount, String message) {
        String guid = emvTlv("00", "A000000727");
        String bankInfo = emvTlv("00", bankBin) + emvTlv("01", accountNo);
        String beneficiary = emvTlv("01", bankInfo);
        String serviceCode = emvTlv("02", "QRIBFTTA");
        String merchantInfo = emvTlv("38", guid + beneficiary + serviceCode);

        String cleanAmount = amount.max(BigDecimal.ZERO).setScale(0, RoundingMode.HALF_UP).toPlainString();
        String safePurpose = message == null ? "ROOMCARE" : message.replaceAll("[^A-Za-z0-9 \\-_]", "");
        if (safePurpose.length() > 50) safePurpose = safePurpose.substring(0, 50);

        String additionalData = emvTlv("62", emvTlv("08", safePurpose));
        String body = emvTlv("00", "01")
                + emvTlv("01", "12")
                + merchantInfo
                + emvTlv("53", "704")
                + emvTlv("54", cleanAmount)
                + emvTlv("58", "VN")
                + additionalData
                + "6304";
        return body + crc16Ccitt(body);
    }

    private String emvTlv(String tag, String value) {
        String len = String.format("%02d", value.length());
        return tag + len + value;
    }

    private String crc16Ccitt(String input) {
        int crc = 0xFFFF;
        for (byte b : input.getBytes(StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = (crc << 1) ^ 0x1021;
                } else {
                    crc <<= 1;
                }
            }
        }
        return String.format("%04X", crc & 0xFFFF);
    }

    @Override
    public Page<TenantPaymentResponse> payments(Tenant tenant, Pageable pageable) {
        List<Long> invoiceIds = invoiceRepository.findByTenantIdOrderByBillingMonthDescCreatedAtDesc(tenant.getId())
                .stream()
                .filter(this::isVisibleToTenant)
                .map(Invoice::getId)
                .collect(Collectors.toList());
        if (invoiceIds.isEmpty()) {
            return Page.empty(pageable);
        }
        Page<Payment> page = paymentRepository.findByInvoiceIdInOrderByPaidAtDesc(invoiceIds, pageable);
        List<TenantPaymentResponse> items = page.getContent().stream()
                .map(p -> new TenantPaymentResponse(
                        p.getId(),
                        p.getInvoice().getId(),
                        p.getPaidAt(),
                        p.getAmount(),
                        p.getPaymentMethod().name(),
                        "CONFIRMED"
                ))
                .collect(Collectors.toList());
        return new PageImpl<>(items, pageable, page.getTotalElements());
    }

    @Override
    public Optional<AmountDue> amountDue(Tenant tenant) {
        List<Invoice> unpaid = invoiceRepository
                .findByTenantIdAndRemainingAmountGreaterThanOrderByDueDateAsc(tenant.getId(), BigDecimal.ZERO)
                .stream()
                .filter(this::isVisibleToTenant)
                .collect(Collectors.toList());
        if (unpaid.isEmpty()) {
            return Optional.empty();
        }
        BigDecimal totalRemaining = unpaid.stream()
                .map(Invoice::getRemainingAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDate earliestDue = unpaid.get(0).getDueDate();
        return Optional.of(new AmountDue(totalRemaining, earliestDue));
    }

    private Optional<Contract> findPrimaryContractForTenant(Tenant tenant) {
        if (contractRepository == null || tenant == null || tenant.getId() == null) {
            return Optional.empty();
        }
        Optional<Contract> activeOrSigned = contractRepository
                .findFirstByTenantIdAndStatusInOrderByActivatedAtDescCreatedAtDesc(
                        tenant.getId(), List.of(ContractStatus.ACTIVE, ContractStatus.SIGNED));
        if (activeOrSigned.isPresent()) {
            return activeOrSigned;
        }
        return contractRepository.findByTenantIdOrderByStartDateDescCreatedAtDesc(tenant.getId())
                .stream()
                .filter(c -> c.getStatus() != ContractStatus.DRAFT)
                .findFirst();
    }

    private Optional<Room> findActiveRoom(Tenant tenant) {
        if (contractRepository != null && tenant != null && tenant.getId() != null) {
            Optional<Contract> activeContract = contractRepository
                    .findFirstByTenantIdAndStatusInOrderByActivatedAtDescCreatedAtDesc(
                            tenant.getId(), List.of(ContractStatus.ACTIVE, ContractStatus.SIGNED));
            if (activeContract.isPresent()) {
                return Optional.of(activeContract.get().getRoom());
            }
        }
        if (bookingRequestRepository != null && tenant.getUser() != null) {
            Optional<BookingRequest> approvedBooking = bookingRequestRepository
                    .findFirstByTenantUserIdAndRequestTypeAndStatusOrderByUpdatedAtDesc(
                            tenant.getUser().getId(),
                            BookingRequest.RequestType.BOOKING,
                            BookingRequest.Status.APPROVED
                    );
            if (approvedBooking.isPresent()) {
                return Optional.of(approvedBooking.get().getRoom());
            }
        }
        List<Invoice> tenantInvoices = invoiceRepository
                .findByTenantIdOrderByBillingMonthDescCreatedAtDesc(tenant.getId())
                .stream()
                .filter(this::isVisibleToTenant)
                .collect(Collectors.toList());
        if (!tenantInvoices.isEmpty()) {
            return Optional.of(tenantInvoices.get(0).getRoom());
        }
        // Tuyet doi khong tra phong cua nguoi khac trong cung nha tro
        return Optional.empty();
    }

    private boolean isVisibleToTenant(Invoice invoice) {
        if (invoice == null || invoice.getStatus() == null) {
            return false;
        }
        String name = invoice.getStatus().name();
        return !"DRAFT".equals(name) && !"CANCELLED".equals(name);
    }

    private TenantInvoiceResponse mapInvoice(Invoice invoice) {
        String effectiveStatus = invoice.getStatus().name();
        if (invoice.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0
                && invoice.getDueDate() != null
                && invoice.getDueDate().isBefore(LocalDate.now())
                && isVisibleToTenant(invoice)) {
            effectiveStatus = InvoiceStatus.OVERDUE.name();
        }
        List<TenantPaymentResponse> payments = invoice.getId() != null
                ? paymentRepository.findByInvoiceIdOrderByPaidAtDesc(invoice.getId())
                        .stream()
                        .map(p -> new TenantPaymentResponse(
                                p.getId(),
                                invoice.getId(),
                                p.getPaidAt(),
                                p.getAmount(),
                                p.getPaymentMethod().name(),
                                "CONFIRMED"
                        ))
                        .collect(Collectors.toList())
                : List.of();
        return new TenantInvoiceResponse(
                invoice.getId(),
                invoice.getInvoiceCode(),
                invoice.getBillingMonth(),
                effectiveStatus,
                invoice.getDueDate(),
                invoice.getRoomRent(),
                invoice.getElectricityAmount(),
                invoice.getWaterAmount(),
                invoice.getInternetAmount(),
                invoice.getServiceAmount(),
                invoice.getOtherFees(),
                invoice.getPreviousDebt(),
                invoice.getDiscountAmount(),
                invoice.getTotalAmount(),
                invoice.getPaidAmount(),
                invoice.getRemainingAmount(),
                invoice.getProperty() != null ? invoice.getProperty().getName() : null,
                invoice.getRoom() != null ? invoice.getRoom().getRoomCode() : null,
                invoice.getTenant() != null ? invoice.getTenant().getFullName() : null,
                invoice.getContract() != null ? invoice.getContract().getContractCode() : null,
                invoice.getPrevElectricIndex(),
                invoice.getCurrElectricIndex(),
                invoice.getElectricUsage(),
                invoice.getElectricUnitPrice(),
                invoice.getPrevWaterIndex(),
                invoice.getCurrWaterIndex(),
                invoice.getWaterUsage(),
                invoice.getWaterUnitPrice(),
                invoice.getWaterBillingMode() != null ? invoice.getWaterBillingMode().name() : "METERED",
                invoice.getOccupantCount(),
                invoice.getGarbageFee(),
                invoice.getAdjustmentAmount(),
                invoice.getAdjustmentReason(),
                invoice.getNotes(),
                invoice.getPublishedAt(),
                invoice.getPaymentProofNote(),
                invoice.getPaymentProofUrl(),
                invoice.getPaymentProofSubmittedAt(),
                payments
        );
    }

    @Override
    public Optional<TenantInvoiceResponse> submitPaymentProof(
            Tenant tenant,
            Long invoiceId,
            SubmitPaymentProofRequest request) {
        if (invoiceId == null || request == null) {
            return Optional.empty();
        }
        Optional<Invoice> invoiceOpt = invoiceRepository.findById(invoiceId)
                .filter(inv -> inv.getTenant() != null && inv.getTenant().getId().equals(tenant.getId()))
                .filter(this::isVisibleToTenant);
        if (invoiceOpt.isEmpty()) {
            return Optional.empty();
        }
        Invoice invoice = invoiceOpt.get();
        if (invoice.getStatus() == InvoiceStatus.PAID || invoice.getRemainingAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new RuntimeException("Hóa đơn này đã được thanh toán đủ");
        }
        String note = request.note() != null ? request.note().trim() : "";
        String url = request.proofUrl() != null ? request.proofUrl().trim() : "";
        if (note.isEmpty() && url.isEmpty()) {
            throw new RuntimeException("Vui lòng nhập nội dung giao dịch hoặc đính kèm ảnh biên lai");
        }
        invoice.setPaymentProofNote(note.isEmpty() ? null : note);
        if (request.proofUrl() != null) {
            invoice.setPaymentProofUrl(images.reference(url, UploadedImage.Purpose.PAYMENT_PROOF,
                    tenant.getUser() != null ? tenant.getUser().getId() : null));
        }
        invoice.setPaymentProofSubmittedAt(java.time.LocalDateTime.now());
        // Không tự động đổi trạng thái thành PAID - chỉ chủ trọ xác nhận thực thu mới chốt thanh toán
        Invoice saved = invoiceRepository.save(invoice);

        if (notificationService != null && saved.getLandlord() != null) {
            notificationService.createNotification(
                    saved.getLandlord(),
                    NotificationType.PAYMENT,
                    "Khách gửi minh chứng thanh toán",
                    "Khách thuê " + tenant.getFullName() + " đã gửi minh chứng cho hóa đơn "
                            + saved.getInvoiceCode() + " (Phòng "
                            + (saved.getRoom() != null ? saved.getRoom().getRoomCode() : "")
                            + "). Vui lòng kiểm tra và xác nhận thực thu.",
                    saved.getId()
            );
        }
        return Optional.of(mapInvoice(saved));
    }

    @Override
    public Optional<TenantDebtResponse> debt(Tenant tenant) {
        List<Invoice> visible = invoiceRepository
                .findByTenantIdOrderByBillingMonthDescCreatedAtDesc(tenant.getId())
                .stream()
                .filter(this::isVisibleToTenant)
                .collect(Collectors.toList());
        if (visible.isEmpty()) {
            return Optional.of(new TenantDebtResponse(
                    BigDecimal.ZERO, 0, 0L,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    List.of(), List.of()
            ));
        }

        LocalDate today = LocalDate.now();
        DateTimeFormatter dtFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        BigDecimal totalDebt = BigDecimal.ZERO;
        BigDecimal roomRentDebt = BigDecimal.ZERO;
        BigDecimal utilityServiceDebt = BigDecimal.ZERO;
        BigDecimal previousDebtSum = BigDecimal.ZERO;
        int overdueCount = 0;
        long maxDaysOverdue = 0L;

        List<TenantInvoiceResponse> unpaidInvoices = new ArrayList<>();
        record RawEvt(String type, String ref, String month, BigDecimal delta, LocalDateTime at, String desc) {}
        List<RawEvt> rawEvents = new ArrayList<>();

        for (Invoice inv : visible) {
            BigDecimal rem = inv.getRemainingAmount() != null ? inv.getRemainingAmount() : BigDecimal.ZERO;
            if (rem.compareTo(BigDecimal.ZERO) > 0) {
                unpaidInvoices.add(mapInvoice(inv));
                totalDebt = totalDebt.add(rem);
                if (inv.getDueDate() != null && inv.getDueDate().isBefore(today)) {
                    overdueCount++;
                    long d = ChronoUnit.DAYS.between(inv.getDueDate(), today);
                    if (d > maxDaysOverdue) maxDaysOverdue = d;
                }
                BigDecimal rentPart = inv.getRoomRent() != null ? inv.getRoomRent() : BigDecimal.ZERO;
                BigDecimal utilPart = BigDecimal.ZERO
                        .add(inv.getElectricityAmount() != null ? inv.getElectricityAmount() : BigDecimal.ZERO)
                        .add(inv.getWaterAmount() != null ? inv.getWaterAmount() : BigDecimal.ZERO)
                        .add(inv.getInternetAmount() != null ? inv.getInternetAmount() : BigDecimal.ZERO)
                        .add(inv.getGarbageFee() != null ? inv.getGarbageFee() : BigDecimal.ZERO)
                        .add(inv.getServiceAmount() != null ? inv.getServiceAmount() : BigDecimal.ZERO)
                        .add(inv.getOtherFees() != null ? inv.getOtherFees() : BigDecimal.ZERO);
                BigDecimal prevPart = inv.getPreviousDebt() != null ? inv.getPreviousDebt() : BigDecimal.ZERO;
                BigDecimal invTotal = inv.getTotalAmount() != null && inv.getTotalAmount().compareTo(BigDecimal.ZERO) > 0
                        ? inv.getTotalAmount() : BigDecimal.ONE;
                if (rem.compareTo(invTotal) >= 0) {
                    roomRentDebt = roomRentDebt.add(rentPart);
                    utilityServiceDebt = utilityServiceDebt.add(utilPart);
                    previousDebtSum = previousDebtSum.add(prevPart);
                } else {
                    BigDecimal rRent = rentPart.multiply(rem).divide(invTotal, 0, RoundingMode.HALF_UP);
                    BigDecimal rPrev = prevPart.multiply(rem).divide(invTotal, 0, RoundingMode.HALF_UP);
                    BigDecimal rUtil = rem.subtract(rRent).subtract(rPrev).max(BigDecimal.ZERO);
                    roomRentDebt = roomRentDebt.add(rRent);
                    utilityServiceDebt = utilityServiceDebt.add(rUtil);
                    previousDebtSum = previousDebtSum.add(rPrev);
                }
            }

            LocalDateTime invAt = inv.getCreatedAt() != null
                    ? inv.getCreatedAt()
                    : LocalDate.parse(inv.getBillingMonth() + "-01").atStartOfDay();
            rawEvents.add(new RawEvt(
                    "INVOICE",
                    inv.getInvoiceCode(),
                    inv.getBillingMonth(),
                    inv.getTotalAmount(),
                    invAt,
                    "Phát hành hóa đơn kỳ " + inv.getBillingMonth()
            ));
            for (Payment p : paymentRepository.findByInvoiceIdOrderByPaidAtDesc(inv.getId())) {
                String methodVi = "BANK_TRANSFER".equals(p.getPaymentMethod().name()) ? "Chuyển khoản" : "Tiền mặt";
                rawEvents.add(new RawEvt(
                        "PAYMENT",
                        p.getTransactionCode() != null ? p.getTransactionCode() : inv.getInvoiceCode(),
                        inv.getBillingMonth(),
                        p.getAmount().negate(),
                        p.getPaidAt(),
                        "Thanh toán (" + methodVi + ") hóa đơn kỳ " + inv.getBillingMonth()
                ));
            }
        }

        rawEvents.sort(Comparator.comparing(RawEvt::at));
        BigDecimal running = BigDecimal.ZERO;
        List<DebtHistoryItemResponse> history = new ArrayList<>();
        for (RawEvt ev : rawEvents) {
            running = running.add(ev.delta());
            history.add(new DebtHistoryItemResponse(
                    ev.type(),
                    ev.ref(),
                    ev.month(),
                    ev.delta(),
                    running,
                    ev.at().format(dtFmt),
                    ev.desc()
            ));
        }
        Collections.reverse(history);

        return Optional.of(new TenantDebtResponse(
                totalDebt,
                overdueCount,
                maxDaysOverdue,
                roomRentDebt,
                utilityServiceDebt,
                previousDebtSum,
                unpaidInvoices,
                history
        ));
    }

    @Override
    public List<UtilityRecordResponse> utilities(Tenant tenant) {
        if (utilityRecordRepository == null) {
            return List.of();
        }
        Optional<Room> roomOpt = findPrimaryContractForTenant(tenant)
                .map(Contract::getRoom)
                .or(() -> findActiveRoom(tenant));
        if (roomOpt.isEmpty()) {
            return List.of();
        }
        Room r = roomOpt.get();
        return utilityRecordRepository.findByRoomIdOrderByBillingMonthDesc(r.getId())
                .stream()
                .map(u -> {
                    UtilityRecordResponse res = new UtilityRecordResponse();
                    res.setId(u.getId());
                    res.setPropertyId(u.getProperty() != null ? u.getProperty().getId() : null);
                    res.setPropertyName(u.getProperty() != null ? u.getProperty().getName() : null);
                    res.setRoomId(r.getId());
                    res.setRoomCode(r.getRoomCode());
                    res.setBillingMonth(u.getBillingMonth());
                    res.setPrevElectricIndex(u.getPrevElectricIndex());
                    res.setCurrElectricIndex(u.getCurrElectricIndex());
                    res.setElectricUsage(u.getElectricUsage());
                    res.setElectricUnitPrice(u.getElectricUnitPrice());
                    res.setElectricityAmount(u.getElectricityAmount());
                    res.setPrevWaterIndex(u.getPrevWaterIndex());
                    res.setCurrWaterIndex(u.getCurrWaterIndex());
                    res.setWaterUsage(u.getWaterUsage());
                    res.setWaterUnitPrice(u.getWaterUnitPrice());
                    res.setWaterAmount(u.getWaterAmount());
                    res.setInternetFee(u.getInternetFee());
                    res.setServiceFee(u.getServiceFee());
                    res.setTotalUtilityAmount(u.getTotalUtilityAmount());
                    res.setAdjustment(Boolean.TRUE.equals(u.getIsAdjustment()));
                    res.setAdjustmentReason(u.getAdjustmentReason());
                    res.setNotes(u.getNotes());
                    res.setCreatedAt(u.getCreatedAt());
                    res.setUpdatedAt(u.getUpdatedAt());
                    return res;
                })
                .collect(Collectors.toList());
    }

    private <T> Page<T> paginate(List<T> items, Pageable pageable) {
        int start = (int) pageable.getOffset();
        if (start >= items.size()) {
            return new PageImpl<>(List.of(), pageable, items.size());
        }
        int end = Math.min(start + pageable.getPageSize(), items.size());
        return new PageImpl<>(items.subList(start, end), pageable, items.size());
    }
}
