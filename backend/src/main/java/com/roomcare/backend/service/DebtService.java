package com.roomcare.backend.service;

import com.roomcare.backend.dto.debt.DebtExportResponse;
import com.roomcare.backend.dto.debt.DebtHistoryItemResponse;
import com.roomcare.backend.dto.debt.DebtSummaryResponse;
import com.roomcare.backend.dto.debt.RemindDebtRequest;
import com.roomcare.backend.dto.debt.RemindDebtResponse;
import com.roomcare.backend.dto.debt.RoomTenantDebtResponse;
import com.roomcare.backend.dto.invoice.InvoiceResponse;
import com.roomcare.backend.entity.Invoice;
import com.roomcare.backend.entity.InvoiceStatus;
import com.roomcare.backend.entity.NotificationType;
import com.roomcare.backend.entity.Payment;
import com.roomcare.backend.entity.Tenant;
import com.roomcare.backend.repository.InvoiceRepository;
import com.roomcare.backend.repository.PaymentRepository;
import com.roomcare.backend.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DebtService {

    private static final DateTimeFormatter DT_DISPLAY = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final TenantRepository tenantRepository;

    @Autowired(required = false)
    private NotificationService notificationService;

    @Transactional(readOnly = true)
    public DebtSummaryResponse getDebts(
            Long landlordId,
            Long roomId,
            Long tenantId,
            String month,
            String overdueLevel,
            String keyword) {

        String normalizedMonth = (month != null && !month.isBlank()) ? month.trim() : null;
        String normalizedKeyword = (keyword != null && !keyword.isBlank()) ? keyword.trim().toLowerCase() : null;
        String normalizedLevel = (overdueLevel != null && !overdueLevel.isBlank()) ? overdueLevel.trim().toUpperCase() : null;

        List<Invoice> allInvoices = invoiceRepository.findAllByLandlordWithDetails(landlordId);

        List<Invoice> filteredInvoices = allInvoices.stream()
                .filter(inv -> inv.getStatus() != InvoiceStatus.DRAFT && inv.getStatus() != InvoiceStatus.CANCELLED)
                .filter(inv -> roomId == null || inv.getRoom().getId().equals(roomId))
                .filter(inv -> tenantId == null || (inv.getTenant() != null && inv.getTenant().getId().equals(tenantId)))
                .filter(inv -> normalizedMonth == null || inv.getBillingMonth().equals(normalizedMonth))
                .collect(Collectors.toList());

        Map<String, List<Invoice>> grouped = new LinkedHashMap<>();
        for (Invoice inv : filteredInvoices) {
            String key = inv.getRoom().getId() + "_" + (inv.getTenant() != null ? inv.getTenant().getId() : 0L);
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(inv);
        }

        List<RoomTenantDebtResponse> items = new ArrayList<>();
        for (List<Invoice> groupInvoices : grouped.values()) {
            RoomTenantDebtResponse item = buildDebtGroup(groupInvoices);
            if (item.getTotalDebt().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            if (normalizedLevel != null && !normalizedLevel.equals(item.getOverdueLevel())) {
                continue;
            }
            if (normalizedKeyword != null && !matchesKeyword(item, normalizedKeyword)) {
                continue;
            }
            items.add(item);
        }

        items.sort(Comparator
                .comparingLong(RoomTenantDebtResponse::getMaxDaysOverdue).reversed()
                .thenComparing(RoomTenantDebtResponse::getTotalDebt, Comparator.reverseOrder()));

        BigDecimal totalDebtAmount = items.stream()
                .map(RoomTenantDebtResponse::getTotalDebt)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int totalUnpaidInvoices = items.stream().mapToInt(RoomTenantDebtResponse::getUnpaidInvoicesCount).sum();
        int totalOverdueInvoices = items.stream().mapToInt(RoomTenantDebtResponse::getOverdueInvoicesCount).sum();

        LocalDate today = LocalDate.now();
        String currentYm = normalizedMonth != null ? normalizedMonth : YearMonth.now().toString();
        BigDecimal overdueDebtAmount = BigDecimal.ZERO;
        BigDecimal currentMonthDebtAmount = BigDecimal.ZERO;
        Set<Long> overdueTenants = new HashSet<>();
        Set<Long> currentMonthTenants = new HashSet<>();
        BigDecimal billedInCurrentMonth = BigDecimal.ZERO;
        BigDecimal collectedThisMonthAmount = BigDecimal.ZERO;

        for (Invoice inv : allInvoices) {
            if (inv.getStatus() == InvoiceStatus.DRAFT || inv.getStatus() == InvoiceStatus.CANCELLED) {
                continue;
            }
            if (currentYm.equals(inv.getBillingMonth())) {
                billedInCurrentMonth = billedInCurrentMonth.add(inv.getTotalAmount());
                collectedThisMonthAmount = collectedThisMonthAmount.add(inv.getPaidAmount());
                if (inv.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0) {
                    currentMonthDebtAmount = currentMonthDebtAmount.add(inv.getRemainingAmount());
                    if (inv.getTenant() != null) {
                        currentMonthTenants.add(inv.getTenant().getId());
                    }
                }
            }
            if (inv.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0 && inv.getDueDate().isBefore(today)) {
                overdueDebtAmount = overdueDebtAmount.add(inv.getRemainingAmount());
                if (inv.getTenant() != null) {
                    overdueTenants.add(inv.getTenant().getId());
                }
            }
        }

        BigDecimal totalAllBilled = allInvoices.stream()
                .filter(inv -> inv.getStatus() != InvoiceStatus.DRAFT && inv.getStatus() != InvoiceStatus.CANCELLED)
                .map(Invoice::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalAllPaid = allInvoices.stream()
                .filter(inv -> inv.getStatus() != InvoiceStatus.DRAFT && inv.getStatus() != InvoiceStatus.CANCELLED)
                .map(Invoice::getPaidAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        double collectionRatePercent = totalAllBilled.compareTo(BigDecimal.ZERO) > 0
                ? totalAllPaid.multiply(new BigDecimal("100"))
                        .divide(totalAllBilled, 1, RoundingMode.HALF_UP)
                        .doubleValue()
                : 100.0;

        return new DebtSummaryResponse(
                totalDebtAmount,
                totalUnpaidInvoices,
                totalOverdueInvoices,
                items.size(),
                overdueDebtAmount,
                overdueTenants.size(),
                currentMonthDebtAmount,
                currentMonthTenants.size(),
                collectedThisMonthAmount,
                collectionRatePercent,
                items
        );
    }

    @Transactional
    public RemindDebtResponse sendDebtReminders(Long landlordId, RemindDebtRequest req) {
        DebtSummaryResponse summary = getDebts(landlordId, null, null, null, null, null);
        Set<Long> targetIds = (req != null && req.tenantIds() != null && !req.tenantIds().isEmpty())
                ? new HashSet<>(req.tenantIds())
                : null;
        String customMsg = req != null && req.customMessage() != null && !req.customMessage().isBlank()
                ? req.customMessage().trim()
                : null;

        NumberFormat vndFmt = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        int notifiedCount = 0;
        int skippedCount = 0;
        List<String> notifiedTenants = new ArrayList<>();

        for (RoomTenantDebtResponse item : summary.getItems()) {
            if (targetIds != null && (item.getTenantId() == null || !targetIds.contains(item.getTenantId()))) {
                continue;
            }
            if (item.getTenantId() == null) {
                skippedCount++;
                continue;
            }
            Optional<Tenant> tenantOpt = tenantRepository.findById(item.getTenantId());
            if (tenantOpt.isEmpty() || tenantOpt.get().getUser() == null) {
                skippedCount++;
                continue;
            }
            Tenant tenant = tenantOpt.get();
            String amountStr = vndFmt.format(item.getTotalDebt()) + " VNĐ";
            String title = "Nhắc thanh toán tiền phòng " + (item.getRoomCode() != null ? item.getRoomCode() : "");
            String body = customMsg != null
                    ? customMsg.replace("{amount}", amountStr).replace("{room}", Objects.toString(item.getRoomCode(), ""))
                    : "Xin chào " + tenant.getFullName() + ", phòng " + Objects.toString(item.getRoomCode(), "")
                            + " hiện còn công nợ " + amountStr
                            + (item.getMaxDaysOverdue() > 0 ? " (quá hạn " + item.getMaxDaysOverdue() + " ngày)." : ".")
                            + " Vui lòng kiểm tra và thanh toán sớm.";
            if (notificationService != null) {
                notificationService.createNotification(
                        tenant.getUser(),
                        NotificationType.PAYMENT,
                        title,
                        body,
                        item.getLatestInvoiceId()
                );
            }
            notifiedCount++;
            notifiedTenants.add(tenant.getFullName() + " (P." + item.getRoomCode() + ")");
        }

        String msg = notifiedCount > 0
                ? "Đã gửi nhắc nợ đến " + notifiedCount + " người thuê."
                : "Chưa gửi được nhắc nợ (người thuê chưa kích hoạt tài khoản ứng dụng).";
        return new RemindDebtResponse(notifiedCount, skippedCount, notifiedTenants, msg);
    }

    @Transactional(readOnly = true)
    public DebtExportResponse exportDebtReport(
            Long landlordId,
            Long roomId,
            String month,
            String overdueLevel,
            String keyword) {
        DebtSummaryResponse summary = getDebts(landlordId, roomId, null, month, overdueLevel, keyword);
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("Phong,Nha tro,Nguoi thue,So dien thoai,Tong da lap,Da thanh toan,Con no,So HD qua han,So ngay tre toi da,Muc do\n");
        for (RoomTenantDebtResponse item : summary.getItems()) {
            sb.append(csvCell(item.getRoomCode())).append(',')
                    .append(csvCell(item.getPropertyName())).append(',')
                    .append(csvCell(item.getTenantName())).append(',')
                    .append(csvCell(item.getTenantPhone())).append(',')
                    .append(item.getTotalBilled().toPlainString()).append(',')
                    .append(item.getTotalPaid().toPlainString()).append(',')
                    .append(item.getTotalDebt().toPlainString()).append(',')
                    .append(item.getOverdueInvoicesCount()).append(',')
                    .append(item.getMaxDaysOverdue()).append(',')
                    .append(csvCell(item.getOverdueLevel()))
                    .append('\n');
        }
        String todayTag = LocalDate.now().toString();
        return new DebtExportResponse(
                "roomcare_cong_no_" + todayTag + ".csv",
                sb.toString(),
                LocalDateTime.now().format(DT_DISPLAY)
        );
    }

    private String csvCell(String raw) {
        if (raw == null) return "";
        String escaped = raw.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    @Transactional(readOnly = true)
    public RoomTenantDebtResponse getTenantDebtDetail(Long landlordId, Long tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy người thuê"));

        if (!tenant.getLandlord().getId().equals(landlordId)) {
            throw new RuntimeException("Bạn không có quyền xem công nợ của người thuê này");
        }

        List<Invoice> invoices = invoiceRepository.findByTenantIdAndLandlordIdWithDetails(tenantId, landlordId)
                .stream()
                .filter(inv -> inv.getStatus() != InvoiceStatus.DRAFT && inv.getStatus() != InvoiceStatus.CANCELLED)
                .collect(Collectors.toList());
        if (invoices.isEmpty()) {
            RoomTenantDebtResponse empty = new RoomTenantDebtResponse();
            empty.setTenantId(tenant.getId());
            empty.setTenantName(tenant.getFullName());
            empty.setTenantPhone(tenant.getPhone());
            empty.setPropertyId(tenant.getProperty().getId());
            empty.setPropertyName(tenant.getProperty().getName());
            empty.setTotalBilled(BigDecimal.ZERO);
            empty.setTotalPaid(BigDecimal.ZERO);
            empty.setTotalDebt(BigDecimal.ZERO);
            empty.setOverdueLevel("NOT_DUE");
            return empty;
        }

        return buildDebtGroup(invoices);
    }

    private RoomTenantDebtResponse buildDebtGroup(List<Invoice> invoices) {
        Invoice sample = invoices.get(0);
        LocalDate today = LocalDate.now();

        BigDecimal totalBilled = BigDecimal.ZERO;
        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal totalDebt = BigDecimal.ZERO;
        int overdueCount = 0;
        long maxDaysOverdue = 0L;

        List<InvoiceResponse> unpaidInvoices = new ArrayList<>();
        List<DebtEvent> rawEvents = new ArrayList<>();

        for (Invoice inv : invoices) {
            totalBilled = totalBilled.add(inv.getTotalAmount());
            totalPaid = totalPaid.add(inv.getPaidAmount());
            totalDebt = totalDebt.add(inv.getRemainingAmount());

            long daysOverdue = 0;
            if (inv.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0 && inv.getDueDate().isBefore(today)) {
                daysOverdue = ChronoUnit.DAYS.between(inv.getDueDate(), today);
                overdueCount++;
                if (daysOverdue > maxDaysOverdue) {
                    maxDaysOverdue = daysOverdue;
                }
            }

            if (inv.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0) {
                unpaidInvoices.add(toInvoiceResponse(inv, daysOverdue));
            }

            LocalDateTime invTime = inv.getCreatedAt() != null
                    ? inv.getCreatedAt()
                    : LocalDate.parse(inv.getBillingMonth() + "-01").atStartOfDay();
            rawEvents.add(new DebtEvent(
                    "INVOICE",
                    inv.getInvoiceCode(),
                    inv.getBillingMonth(),
                    inv.getTotalAmount(),
                    invTime,
                    "Phát sinh hóa đơn kỳ " + inv.getBillingMonth()
            ));

            List<Payment> payments = paymentRepository.findByInvoiceIdOrderByPaidAtDesc(inv.getId());
            for (Payment p : payments) {
                String methodLabel = "BANK_TRANSFER".equals(p.getPaymentMethod().name()) ? "Chuyển khoản" : "Tiền mặt";
                String code = p.getTransactionCode() != null ? " (" + p.getTransactionCode() + ")" : "";
                rawEvents.add(new DebtEvent(
                        "PAYMENT",
                        p.getTransactionCode() != null ? p.getTransactionCode() : inv.getInvoiceCode(),
                        inv.getBillingMonth(),
                        p.getAmount().negate(),
                        p.getPaidAt(),
                        "Thu " + methodLabel + code + " cho kỳ " + inv.getBillingMonth()
                ));
            }
        }

        unpaidInvoices.sort(Comparator.comparing(InvoiceResponse::getDueDate));

        rawEvents.sort(Comparator.comparing(e -> e.occurredAt));
        BigDecimal runningBalance = BigDecimal.ZERO;
        List<DebtHistoryItemResponse> history = new ArrayList<>();
        for (DebtEvent ev : rawEvents) {
            runningBalance = runningBalance.add(ev.delta);
            history.add(new DebtHistoryItemResponse(
                    ev.type,
                    ev.referenceCode,
                    ev.billingMonth,
                    ev.delta,
                    runningBalance,
                    ev.occurredAt.format(DT_DISPLAY),
                    ev.description
            ));
        }
        Collections.reverse(history);

        RoomTenantDebtResponse response = new RoomTenantDebtResponse();
        response.setRoomId(sample.getRoom().getId());
        response.setRoomCode(sample.getRoom().getRoomCode());
        response.setPropertyId(sample.getProperty().getId());
        response.setPropertyName(sample.getProperty().getName());
        if (sample.getTenant() != null) {
            response.setTenantId(sample.getTenant().getId());
            response.setTenantName(sample.getTenant().getFullName());
            response.setTenantPhone(sample.getTenant().getPhone());
        }
        response.setTotalBilled(totalBilled);
        response.setTotalPaid(totalPaid);
        response.setTotalDebt(totalDebt);
        response.setUnpaidInvoicesCount(unpaidInvoices.size());
        response.setOverdueInvoicesCount(overdueCount);
        response.setMaxDaysOverdue(maxDaysOverdue);
        response.setOverdueLevel(resolveOverdueLevel(maxDaysOverdue));
        response.setLatestInvoiceId(!unpaidInvoices.isEmpty() ? unpaidInvoices.get(0).getId() : sample.getId());
        response.setUnpaidInvoices(unpaidInvoices);
        response.setDebtHistory(history);
        return response;
    }

    private String resolveOverdueLevel(long maxDaysOverdue) {
        if (maxDaysOverdue <= 0) {
            return "NOT_DUE";
        }
        if (maxDaysOverdue <= 7) {
            return "OVERDUE_1_7";
        }
        if (maxDaysOverdue <= 30) {
            return "OVERDUE_8_30";
        }
        return "OVERDUE_30_PLUS";
    }

    private boolean matchesKeyword(RoomTenantDebtResponse item, String keyword) {
        return (item.getRoomCode() != null && item.getRoomCode().toLowerCase().contains(keyword))
                || (item.getPropertyName() != null && item.getPropertyName().toLowerCase().contains(keyword))
                || (item.getTenantName() != null && item.getTenantName().toLowerCase().contains(keyword))
                || (item.getTenantPhone() != null && item.getTenantPhone().toLowerCase().contains(keyword));
    }

    private InvoiceResponse toInvoiceResponse(Invoice inv, long daysOverdue) {
        InvoiceResponse res = new InvoiceResponse();
        res.setId(inv.getId());
        res.setInvoiceCode(inv.getInvoiceCode());
        res.setPropertyId(inv.getProperty().getId());
        res.setPropertyName(inv.getProperty().getName());
        res.setRoomId(inv.getRoom().getId());
        res.setRoomCode(inv.getRoom().getRoomCode());
        if (inv.getTenant() != null) {
            res.setTenantId(inv.getTenant().getId());
            res.setTenantName(inv.getTenant().getFullName());
            res.setTenantPhone(inv.getTenant().getPhone());
        }
        res.setBillingMonth(inv.getBillingMonth());
        res.setUtilityRecordId(inv.getUtilityRecordId());
        if (inv.getContract() != null) {
            res.setContractId(inv.getContract().getId());
            res.setContractCode(inv.getContract().getContractCode());
        }
        res.setRoomRent(inv.getRoomRent());
        res.setElectricityAmount(inv.getElectricityAmount());
        res.setWaterAmount(inv.getWaterAmount());
        res.setInternetAmount(inv.getInternetAmount());
        res.setGarbageFee(inv.getGarbageFee());
        res.setServiceAmount(inv.getServiceAmount());
        res.setOtherFees(inv.getOtherFees());
        res.setPreviousDebt(inv.getPreviousDebt());
        res.setAdjustmentAmount(inv.getAdjustmentAmount());
        res.setAdjustmentReason(inv.getAdjustmentReason());
        res.setDiscountAmount(inv.getDiscountAmount());
        res.setTotalAmount(inv.getTotalAmount());
        res.setPaidAmount(inv.getPaidAmount());
        res.setRemainingAmount(inv.getRemainingAmount());
        res.setPrevElectricIndex(inv.getPrevElectricIndex());
        res.setCurrElectricIndex(inv.getCurrElectricIndex());
        res.setElectricUsage(inv.getElectricUsage());
        res.setElectricUnitPrice(inv.getElectricUnitPrice());
        res.setPrevWaterIndex(inv.getPrevWaterIndex());
        res.setCurrWaterIndex(inv.getCurrWaterIndex());
        res.setWaterUsage(inv.getWaterUsage());
        res.setWaterUnitPrice(inv.getWaterUnitPrice());
        res.setWaterBillingMode(inv.getWaterBillingMode() != null ? inv.getWaterBillingMode().name() : null);
        res.setOccupantCount(inv.getOccupantCount());
        res.setStatus(daysOverdue > 0 && inv.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0
                ? InvoiceStatus.OVERDUE
                : inv.getStatus());
        res.setDueDate(inv.getDueDate());
        res.setDaysOverdue(daysOverdue);
        res.setNotes(inv.getNotes());
        res.setPaymentProofNote(inv.getPaymentProofNote());
        res.setPaymentProofUrl(inv.getPaymentProofUrl());
        res.setPaymentProofSubmittedAt(inv.getPaymentProofSubmittedAt());
        res.setPublishedAt(inv.getPublishedAt());
        res.setCreatedAt(inv.getCreatedAt());
        res.setUpdatedAt(inv.getUpdatedAt());
        return res;
    }

    private record DebtEvent(
            String type,
            String referenceCode,
            String billingMonth,
            BigDecimal delta,
            LocalDateTime occurredAt,
            String description
    ) {}
}
