package com.roomcare.backend.service;

import com.roomcare.backend.dto.contract.RenewalRequestCreate;
import com.roomcare.backend.dto.contract.RenewalRequestDecision;
import com.roomcare.backend.dto.contract.RenewalRequestResponse;
import com.roomcare.backend.entity.Contract;
import com.roomcare.backend.entity.ContractRenewalRequest;
import com.roomcare.backend.entity.ContractRenewalStatus;
import com.roomcare.backend.entity.ContractStatus;
import com.roomcare.backend.entity.NotificationType;
import com.roomcare.backend.entity.Tenant;
import com.roomcare.backend.entity.User;
import com.roomcare.backend.repository.ContractRenewalRequestRepository;
import com.roomcare.backend.repository.ContractRepository;
import jakarta.transaction.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class ContractRenewalService {
    private final ContractRenewalRequestRepository requests;
    private final ContractRepository contracts;
    private final ContractService contractService;
    private final NotificationService notifications;

    @Transactional
    public RenewalRequestResponse request(User tenantUser, Long contractId, String requestKey, RenewalRequestCreate body) {
        String normalizedKey = normalizeKey(requestKey);
        var byKey = requests.findByRequestKey(normalizedKey);
        if (byKey.isPresent()) {
            ContractRenewalRequest existing = byKey.get();
            if (!existing.getContract().getId().equals(contractId)
                    || existing.getTenant().getUser() == null
                    || !existing.getTenant().getUser().getId().equals(tenantUser.getId())) {
                throw conflict("Idempotency-Key đã được dùng cho yêu cầu khác");
            }
            return toResponse(existing);
        }

        Contract contract = contracts.findByIdForUpdate(contractId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hợp đồng"));
        Tenant tenant = contract.getTenant();
        if (tenant.getUser() == null || !tenant.getUser().getId().equals(tenantUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Hợp đồng không thuộc tài khoản người thuê này");
        }
        if (contract.getStatus() != ContractStatus.ACTIVE) {
            throw conflict("Chỉ có thể yêu cầu gia hạn hợp đồng đang hiệu lực");
        }

        var pending = requests.findFirstByPendingContractId(contractId);
        if (pending.isPresent()) {
            return toResponse(pending.get());
        }

        ContractRenewalRequest renewal = new ContractRenewalRequest();
        renewal.setContract(contract);
        renewal.setTenant(tenant);
        renewal.setLandlord(contract.getLandlord());
        renewal.setRequestKey(normalizedKey);
        renewal.setPendingContractId(contractId);
        renewal.setStatus(ContractRenewalStatus.PENDING);
        renewal.setTenantMessage(body == null ? null : trimOrNull(body.message()));
        try {
            renewal = requests.saveAndFlush(renewal);
        } catch (DataIntegrityViolationException duplicate) {
            return requests.findFirstByPendingContractId(contractId)
                    .map(this::toResponse)
                    .orElseThrow(() -> duplicate);
        }

        notifications.createNotification(
                renewal.getLandlord(), NotificationType.CONTRACT,
                "Yêu cầu gia hạn hợp đồng",
                tenant.getFullName() + " đã yêu cầu gia hạn hợp đồng " + contract.getContractCode()
                        + " (phòng " + contract.getRoom().getRoomCode() + ").",
                renewal.getId());
        return toResponse(renewal);
    }

    @Transactional
    public RenewalRequestResponse decide(User landlordUser, Long requestId, RenewalRequestDecision decision) {
        ContractRenewalRequest renewal = requests.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu gia hạn"));
        if (!renewal.getLandlord().getId().equals(landlordUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Yêu cầu không thuộc chủ nhà này");
        }
        if (decision.status() != ContractRenewalStatus.APPROVED && decision.status() != ContractRenewalStatus.REJECTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái phản hồi phải là APPROVED hoặc REJECTED");
        }
        if (renewal.getStatus() != ContractRenewalStatus.PENDING) {
            if (renewal.getStatus() == decision.status()) {
                return toResponse(renewal); // Idempotent retry: never create a second renewal draft.
            }
            throw conflict("Yêu cầu đã được xử lý");
        }

        Contract original = renewal.getContract();
        Contract draft = null;
        if (decision.status() == ContractRenewalStatus.APPROVED) {
            if (original.getStatus() != ContractStatus.ACTIVE) {
                throw conflict("Hợp đồng gốc không còn hiệu lực");
            }
            draft = contractService.createRenewalDraft(landlordUser.getId(), original.getId());
        }

        renewal.setStatus(decision.status());
        renewal.setPendingContractId(null);
        renewal.setResponseNote(decision.responseNote() == null ? null : trimOrNull(decision.responseNote()));
        renewal.setRespondedAt(LocalDateTime.now());
        renewal.setRenewalContract(draft);
        ContractRenewalRequest saved = requests.save(renewal);

        User tenantUser = saved.getTenant().getUser();
        if (tenantUser != null) {
            String resultText = decision.status() == ContractRenewalStatus.APPROVED ? "chấp nhận" : "từ chối";
            String draftText = draft == null ? "" : " Hợp đồng gia hạn đang ở trạng thái nháp (DRAFT).";
            String responseNoteText = saved.getResponseNote() == null ? "" : " Ghi chú từ chủ nhà: " + saved.getResponseNote();
            notifications.createNotification(
                    tenantUser, NotificationType.CONTRACT,
                    "Kết quả yêu cầu gia hạn",
                    "Chủ nhà đã " + resultText + " yêu cầu gia hạn hợp đồng "
                            + original.getContractCode() + "." + draftText + responseNoteText,
                    saved.getId());
        }
        return toResponse(saved);
    }

    @Transactional(Transactional.TxType.SUPPORTS)
    public List<RenewalRequestResponse> forLandlord(User landlord) {
        return requests.findAllForLandlord(landlord.getId()).stream().map(this::toResponse).toList();
    }

    @Transactional(Transactional.TxType.SUPPORTS)
    public List<RenewalRequestResponse> forTenant(User tenant) {
        return requests.findAllForTenantUser(tenant.getId()).stream().map(this::toResponse).toList();
    }

    private RenewalRequestResponse toResponse(ContractRenewalRequest request) {
        Contract contract = request.getContract();
        Contract draft = request.getRenewalContract();
        return new RenewalRequestResponse(
                request.getId(), contract.getId(), contract.getContractCode(), request.getTenant().getId(),
                request.getTenant().getFullName(), request.getLandlord().getId(), request.getLandlord().getFullName(),
                contract.getProperty().getName(), contract.getRoom().getRoomCode(), contract.getEndDate(),
                request.getStatus(), request.getTenantMessage(), request.getResponseNote(),
                draft == null ? null : draft.getId(), draft == null ? null : draft.getContractCode(),
                draft == null ? null : draft.getStartDate(), draft == null ? null : draft.getEndDate(),
                request.getCreatedAt(), request.getRespondedAt());
    }

    private String normalizeKey(String key) {
        if (key == null || key.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu Idempotency-Key");
        try {
            return UUID.fromString(key.trim()).toString();
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key phải là UUID hợp lệ");
        }
    }

    private String trimOrNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
