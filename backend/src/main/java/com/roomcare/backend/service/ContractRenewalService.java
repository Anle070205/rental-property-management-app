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
                throw conflict("Idempotency-Key Ä‘Ã£ Ä‘Æ°á»£c dÃ¹ng cho yÃªu cáº§u khÃ¡c");
            }
            return toResponse(existing);
        }

        Contract contract = contracts.findByIdForUpdate(contractId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "KhÃ´ng tÃ¬m tháº¥y há»£p Ä‘á»“ng"));
        Tenant tenant = contract.getTenant();
        if (tenant.getUser() == null || !tenant.getUser().getId().equals(tenantUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Há»£p Ä‘á»“ng khÃ´ng thuá»™c tÃ i khoáº£n ngÆ°á»i thuÃª nÃ y");
        }
        if (contract.getStatus() != ContractStatus.ACTIVE) {
            throw conflict("Chá»‰ cÃ³ thá»ƒ yÃªu cáº§u gia háº¡n há»£p Ä‘á»“ng Ä‘ang hiá»‡u lá»±c");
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
                "YÃªu cáº§u gia háº¡n há»£p Ä‘á»“ng",
                tenant.getFullName() + " Ä‘Ã£ yÃªu cáº§u gia háº¡n há»£p Ä‘á»“ng " + contract.getContractCode()
                        + " (phÃ²ng " + contract.getRoom().getRoomCode() + ").",
                renewal.getId());
        return toResponse(renewal);
    }

    @Transactional
    public RenewalRequestResponse decide(User landlordUser, Long requestId, RenewalRequestDecision decision) {
        ContractRenewalRequest renewal = requests.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "KhÃ´ng tÃ¬m tháº¥y yÃªu cáº§u gia háº¡n"));
        if (!renewal.getLandlord().getId().equals(landlordUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "YÃªu cáº§u khÃ´ng thuá»™c chá»§ nhÃ  nÃ y");
        }
        if (decision.status() != ContractRenewalStatus.APPROVED && decision.status() != ContractRenewalStatus.REJECTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tráº¡ng thÃ¡i pháº£n há»“i pháº£i lÃ  APPROVED hoáº·c REJECTED");
        }
        if (renewal.getStatus() != ContractRenewalStatus.PENDING) {
            if (renewal.getStatus() == decision.status()) {
                return toResponse(renewal); // Idempotent retry: never create a second renewal draft.
            }
            throw conflict("YÃªu cáº§u Ä‘Ã£ Ä‘Æ°á»£c xá»­ lÃ½");
        }

        Contract original = renewal.getContract();
        Contract draft = null;
        if (decision.status() == ContractRenewalStatus.APPROVED) {
            if (original.getStatus() != ContractStatus.ACTIVE) {
                throw conflict("Há»£p Ä‘á»“ng gá»‘c khÃ´ng cÃ²n hiá»‡u lá»±c");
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
            String resultText = decision.status() == ContractRenewalStatus.APPROVED ? "cháº¥p nháº­n" : "tá»« chá»‘i";
            String draftText = draft == null ? "" : " Há»£p Ä‘á»“ng gia háº¡n Ä‘ang á»Ÿ tráº¡ng thÃ¡i nhÃ¡p (DRAFT).";
            String responseNoteText = saved.getResponseNote() == null ? "" : " Ghi chú từ chủ nhà: " + saved.getResponseNote();
            notifications.createNotification(
                    tenantUser, NotificationType.CONTRACT,
                    "Káº¿t quáº£ yÃªu cáº§u gia háº¡n",
                    "Chá»§ nhÃ  Ä‘Ã£ " + resultText + " yÃªu cáº§u gia háº¡n há»£p Ä‘á»“ng "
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
        if (key == null || key.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiáº¿u Idempotency-Key");
        try {
            return UUID.fromString(key.trim()).toString();
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key pháº£i lÃ  UUID há»£p lá»‡");
        }
    }

    private String trimOrNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
