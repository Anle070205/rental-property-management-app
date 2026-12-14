package com.roomcare.backend.service;

import com.roomcare.backend.dto.PageResponse;
import com.roomcare.backend.dto.tenant.MyContractResponse;
import com.roomcare.backend.dto.tenant.MyRoomResponse;
import com.roomcare.backend.dto.tenant.SubmitPaymentProofRequest;
import com.roomcare.backend.dto.tenant.TenantDashboardResponse;
import com.roomcare.backend.dto.tenant.TenantDebtResponse;
import com.roomcare.backend.dto.tenant.TenantInvoiceResponse;
import com.roomcare.backend.dto.tenant.TenantPaymentInfoResponse;
import com.roomcare.backend.dto.tenant.TenantPaymentResponse;
import com.roomcare.backend.dto.utility.UtilityRecordResponse;
import com.roomcare.backend.entity.Tenant;
import com.roomcare.backend.entity.User;
import com.roomcare.backend.repository.TenantRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class TenantPortalService {
    private final TenantRepository tenants;
    private final NotificationService notifications;
    private final ObjectProvider<TenantPortalProvider> provider;

    public TenantDashboardResponse dashboard(User user) {
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        long unreadCount = notifications.unreadCount(user);
        List<String> recentUpdates = List.of();
        try {
            var notifPage = notifications.list(user, null, false, 0, 3);
            if (notifPage != null && notifPage.getContent() != null) {
                recentUpdates = notifPage.getContent().stream()
                        .map(n -> n.title() + " · " + n.content())
                        .limit(3)
                        .toList();
            }
        } catch (Exception ignored) {
        }

        if (tenantOpt.isEmpty() || source == null) {
            return new TenantDashboardResponse(
                    user.getFullName(), null, null, null, unreadCount,
                    null, null, null, null, null,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0, recentUpdates
            );
        }
        Tenant tenant = tenantOpt.get();
        var amountDue = source.amountDue(tenant).orElse(null);
        MyRoomResponse roomInfo = source.room(tenant).orElse(null);
        TenantDebtResponse debtInfo = source.debt(tenant).orElse(null);

        Page<TenantInvoiceResponse> latestPage = source.invoices(tenant, null, null, PageRequest.of(0, 1));
        TenantInvoiceResponse latestInv = (latestPage != null && latestPage.hasContent())
                ? latestPage.getContent().get(0)
                : null;

        BigDecimal rentPart = BigDecimal.ZERO;
        BigDecimal utilPart = BigDecimal.ZERO;
        BigDecimal prevDebtPart = BigDecimal.ZERO;
        if (latestInv != null) {
            rentPart = zeroSafe(latestInv.roomRent());
            utilPart = zeroSafe(latestInv.electricityAmount())
                    .add(zeroSafe(latestInv.waterAmount()))
                    .add(zeroSafe(latestInv.internetAmount()))
                    .add(zeroSafe(latestInv.garbageFee()))
                    .add(zeroSafe(latestInv.serviceAmount()))
                    .add(zeroSafe(latestInv.otherFees()));
            prevDebtPart = zeroSafe(latestInv.previousDebt());
        } else if (roomInfo != null) {
            rentPart = zeroSafe(roomInfo.rentPrice());
        }

        return new TenantDashboardResponse(
                user.getFullName(),
                roomInfo != null ? roomInfo.roomCode() : source.activeRoomCode(tenant).orElse(null),
                amountDue == null ? null : amountDue.amount(),
                amountDue == null ? null : amountDue.dueDate(),
                unreadCount,
                roomInfo != null ? roomInfo.address() : null,
                roomInfo != null ? roomInfo.contractEndDate() : null,
                latestInv != null ? latestInv.id() : null,
                latestInv != null ? latestInv.billingMonth() : null,
                latestInv != null && latestInv.status() != null ? latestInv.status() : null,
                rentPart,
                utilPart,
                prevDebtPart,
                debtInfo != null ? debtInfo.totalDebt() : (amountDue != null ? amountDue.amount() : BigDecimal.ZERO),
                debtInfo != null ? debtInfo.overdueInvoiceCount() : 0,
                recentUpdates
        );
    }

    private BigDecimal zeroSafe(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    public TenantDebtResponse debt(User user) {
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        if (tenantOpt.isEmpty() || source == null) {
            return new TenantDebtResponse(
                    BigDecimal.ZERO, 0, 0L,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    List.of(), List.of()
            );
        }
        return source.debt(tenantOpt.get()).orElseGet(() -> new TenantDebtResponse(
                BigDecimal.ZERO, 0, 0L,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                List.of(), List.of()
        ));
    }

    public List<UtilityRecordResponse> utilities(User user) {
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        if (tenantOpt.isEmpty() || source == null) {
            return List.of();
        }
        return source.utilities(tenantOpt.get());
    }

    public MyRoomResponse room(User user) {
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        if (tenantOpt.isEmpty() || source == null) {
            return MyRoomResponse.empty();
        }
        return source.room(tenantOpt.get()).orElseGet(MyRoomResponse::empty);
    }

    public MyContractResponse contract(User user) {
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        if (tenantOpt.isEmpty() || source == null) {
            return MyContractResponse.empty();
        }
        return source.contract(tenantOpt.get()).orElseGet(MyContractResponse::empty);
    }

    public boolean requestRenewal(User user, Long contractId) {
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        return tenantOpt.isPresent() && source != null && source.requestRenewal(tenantOpt.get(), contractId);
    }

    public PageResponse<TenantInvoiceResponse> invoices(User user, String month, String status, int page, int size) {
        if (month != null && !month.matches("[0-9]{4}-(0[1-9]|1[0-2])")) {
            throw new RuntimeException("Tháng phải theo định dạng YYYY-MM");
        }
        if (status != null && !Set.of("UNPAID", "PARTIALLY_PAID", "PAID", "OVERDUE").contains(status)) {
            throw new RuntimeException("Trạng thái hóa đơn không hợp lệ");
        }
        var pageable = pageRequest(page, size);
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        if (tenantOpt.isEmpty() || source == null) {
            return PageResponse.of(List.of(), page, size, 0, 0);
        }
        Page<TenantInvoiceResponse> result = source.invoices(tenantOpt.get(), month, status, pageable);
        return PageResponse.of(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    public Optional<TenantInvoiceResponse> invoice(User user, Long invoiceId) {
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        if (tenantOpt.isEmpty() || source == null) {
            return Optional.empty();
        }
        return source.invoice(tenantOpt.get(), invoiceId);
    }

    public Optional<TenantInvoiceResponse> submitPaymentProof(
            User user,
            Long invoiceId,
            SubmitPaymentProofRequest request) {
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        if (tenantOpt.isEmpty() || source == null) {
            return Optional.empty();
        }
        return source.submitPaymentProof(tenantOpt.get(), invoiceId, request);
    }

    public Optional<TenantPaymentInfoResponse> paymentInfo(User user, Long invoiceId) {
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        if (tenantOpt.isEmpty() || source == null) {
            return Optional.empty();
        }
        Tenant tenant = tenantOpt.get();
        return source.invoice(tenant, invoiceId)
                .filter(invoice -> invoice.remainingAmount().signum() > 0)
                .flatMap(invoice -> source.paymentInfo(tenant, invoiceId));
    }

    public PageResponse<TenantPaymentResponse> payments(User user, int page, int size) {
        var pageable = pageRequest(page, size);
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        TenantPortalProvider source = provider.getIfAvailable();
        if (tenantOpt.isEmpty() || source == null) {
            return PageResponse.of(List.of(), page, size, 0, 0);
        }
        Page<TenantPaymentResponse> result = source.payments(tenantOpt.get(), pageable);
        return PageResponse.of(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    private PageRequest pageRequest(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new RuntimeException("Trang phải từ 0 và kích thước từ 1 đến 100");
        }
        return PageRequest.of(page, size);
    }

    private Optional<Tenant> optionalTenantFor(User user) {
        return tenants.findByUserId(user.getId())
                .or(() -> {
                    Optional<Tenant> byEmailOrPhone = tenants.findFirstByEmailIgnoreCaseOrPhone(
                            user.getEmail(), user.getPhone()
                    );
                    if (byEmailOrPhone.isEmpty() && user.getPhone() != null && !user.getPhone().isBlank()) {
                        byEmailOrPhone = tenants.findFirstByPhoneIn(
                                com.roomcare.backend.util.PhoneNumberUtils.lookupVariants(user.getPhone())
                        );
                    }
                    return byEmailOrPhone
                            .filter(found -> found.getUser() == null || Objects.equals(found.getUser().getId(), user.getId()))
                            .map(found -> {
                                if (found.getUser() == null) {
                                    found.setUser(user);
                                    return tenants.save(found);
                                }
                                return found;
                            });
                });
    }
}
