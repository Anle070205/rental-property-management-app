package com.roomcare.backend.service;

import com.roomcare.backend.dto.health.HealthActionResponse;
import com.roomcare.backend.dto.health.HealthFactorResponse;
import com.roomcare.backend.dto.health.HealthScoreOverviewResponse;
import com.roomcare.backend.dto.health.HealthTrendPointResponse;
import com.roomcare.backend.dto.health.RoomHealthScoreResponse;
import com.roomcare.backend.entity.*;
import com.roomcare.backend.repository.BookingRequestRepository;
import com.roomcare.backend.repository.ContractRepository;
import com.roomcare.backend.repository.IncidentRepository;
import com.roomcare.backend.repository.InvoiceRepository;
import com.roomcare.backend.repository.RoomRepository;
import com.roomcare.backend.repository.UtilityRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class HealthScoreService {

    public static final String FORMULA_SUMMARY =
            "Mặc định 100đ cho phòng mới. Gồm: Tình trạng & Sự cố/Hư hỏng (40đ) + Thanh toán đúng hạn (30đ) + Điện nước ổn định (15đ) + Hợp đồng & Vận hành (15đ). Điểm trung bình toàn nhà chỉ tính trên phòng đang thuê (không tính phòng trống & bảo trì).";

    private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RoomRepository roomRepository;
    private final InvoiceRepository invoiceRepository;
    private final UtilityRecordRepository utilityRecordRepository;
    private final IncidentRepository incidentRepository;
    private final BookingRequestRepository bookingRequestRepository;

    @Autowired(required = false)
    private ContractRepository contractRepository;

    @Transactional(readOnly = true)
    public HealthScoreOverviewResponse getAllRoomHealthScores(
            Long landlordId,
            String ratingLevel,
            Long propertyId) {
        return getAllRoomHealthScores(landlordId, ratingLevel, propertyId, null);
    }

    @Transactional(readOnly = true)
    public HealthScoreOverviewResponse getAllRoomHealthScores(
            Long landlordId,
            String ratingLevel,
            Long propertyId,
            String month) {

        YearMonth targetYm = parseMonthOrNow(month);
        String targetMonthStr = targetYm.toString();

        List<Room> rooms = roomRepository.findByLandlordId(landlordId, PageRequest.of(0, 500)).getContent();
        if (propertyId != null) {
            rooms = rooms.stream()
                    .filter(r -> r.getProperty().getId().equals(propertyId))
                    .collect(Collectors.toList());
        }

        int totalRooms = rooms.size();
        int vacantRoomsCount = (int) rooms.stream().filter(r -> r.getStatus() == RoomStatus.VACANT).count();
        int maintenanceRoomsCount = (int) rooms.stream().filter(r -> r.getStatus() == RoomStatus.MAINTENANCE).count();

        // Figma rule: Trung bình phòng đang thuê — không tính phòng trống và phòng đang bảo trì
        List<Room> occupiedRooms = rooms.stream()
                .filter(r -> r.getStatus() != RoomStatus.VACANT && r.getStatus() != RoomStatus.MAINTENANCE)
                .collect(Collectors.toList());
        int occupiedRoomsCount = occupiedRooms.size();

        List<RoomHealthScoreResponse> allScores = occupiedRooms.stream()
                .map(r -> calculateRoomHealthScore(r, targetMonthStr))
                .sorted(Comparator.comparingInt(RoomHealthScoreResponse::getTotalScore))
                .collect(Collectors.toList());

        int goodCount = (int) allScores.stream().filter(s -> "GOOD".equals(s.getRatingLevel())).count();
        int warningCount = (int) allScores.stream().filter(s -> "WARNING".equals(s.getRatingLevel())).count();
        int riskCount = (int) allScores.stream().filter(s -> "RISK".equals(s.getRatingLevel())).count();
        int average = allScores.isEmpty()
                ? 0
                : (int) Math.round(allScores.stream().mapToInt(RoomHealthScoreResponse::getTotalScore).average().orElse(0));

        List<RoomHealthScoreResponse> filtered = allScores;
        if (ratingLevel != null && !ratingLevel.isBlank()) {
            String target = ratingLevel.trim().toUpperCase();
            filtered = allScores.stream()
                    .filter(s -> target.equals(s.getRatingLevel()))
                    .collect(Collectors.toList());
        }

        return new HealthScoreOverviewResponse(
                average,
                totalRooms,
                occupiedRoomsCount,
                vacantRoomsCount,
                maintenanceRoomsCount,
                goodCount,
                warningCount,
                riskCount,
                targetMonthStr,
                LocalDate.now().format(DISPLAY_DATE),
                FORMULA_SUMMARY,
                filtered
        );
    }

    @Transactional(readOnly = true)
    public RoomHealthScoreResponse getRoomHealthScore(Long landlordId, Long roomId) {
        return getRoomHealthScore(landlordId, roomId, null);
    }

    @Transactional(readOnly = true)
    public RoomHealthScoreResponse getRoomHealthScore(Long landlordId, Long roomId, String month) {
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy phòng"));

        if (!room.getProperty().getLandlord().getId().equals(landlordId)) {
            throw new RuntimeException("Bạn không có quyền xem Health Score của phòng này");
        }

        return calculateRoomHealthScore(room, month);
    }

    @Transactional
    public int syncRoomHealthScore(Room room) {
        if (room == null) {
            return 100;
        }
        Room managed = room.getId() != null
                ? roomRepository.findById(room.getId()).orElse(room)
                : room;
        int score = calculateRoomHealthScore(managed).getTotalScore();
        managed.setHealthScore(score);
        roomRepository.save(managed);
        room.setHealthScore(score);
        return score;
    }

    public RoomHealthScoreResponse calculateRoomHealthScore(Room room) {
        return calculateRoomHealthScore(room, null);
    }

    public RoomHealthScoreResponse calculateRoomHealthScore(Room room, String month) {
        YearMonth targetYm = parseMonthOrNow(month);
        String targetMonthStr = targetYm.toString();
        YearMonth currentYm = YearMonth.now();
        LocalDate referenceDate = targetYm.isBefore(currentYm) ? targetYm.atEndOfMonth() : LocalDate.now();

        List<Invoice> rawInvoices = invoiceRepository != null
                ? invoiceRepository.findByRoomIdOrderByBillingMonthDesc(room.getId())
                : List.of();
        List<Invoice> allValidInvoices = rawInvoices == null
                ? List.of()
                : rawInvoices.stream()
                        .filter(inv -> inv.getStatus() != InvoiceStatus.DRAFT && inv.getStatus() != InvoiceStatus.CANCELLED)
                        .collect(Collectors.toList());
        List<Invoice> invoices = allValidInvoices.stream()
                .filter(inv -> inv.getBillingMonth() == null || inv.getBillingMonth().compareTo(targetMonthStr) <= 0)
                .collect(Collectors.toList());

        List<UtilityRecord> rawUtilities = utilityRecordRepository != null
                ? utilityRecordRepository.findByRoomIdOrderByBillingMonthDesc(room.getId())
                : List.of();
        List<UtilityRecord> allUtilities = rawUtilities == null ? List.of() : rawUtilities;
        List<UtilityRecord> utilities = allUtilities.stream()
                .filter(u -> u.getBillingMonth() == null || u.getBillingMonth().compareTo(targetMonthStr) <= 0)
                .collect(Collectors.toList());

        List<Incident> rawIncidents = incidentRepository != null
                ? incidentRepository.findByRoomIdOrderByCreatedAtDesc(room.getId())
                : List.of();
        List<Incident> incidents = rawIncidents == null ? List.of() : rawIncidents;

        Contract activeContract = resolveActiveContract(room.getId());

        CoreEvaluation eval = evaluateAt(room, invoices, utilities, incidents, activeContract, targetMonthStr, referenceDate, true);

        // Build 6-month trend ending at targetYm
        List<HealthTrendPointResponse> monthlyTrend = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            YearMonth ym = targetYm.minusMonths(i);
            String ymStr = ym.toString();
            String label = "T" + ym.getMonthValue();
            if (i == 0) {
                monthlyTrend.add(new HealthTrendPointResponse(ymStr, label, eval.totalScore));
            } else {
                LocalDate endOfM = ym.atEndOfMonth();
                List<Invoice> subInv = allValidInvoices.stream()
                        .filter(inv -> inv.getBillingMonth() != null && inv.getBillingMonth().compareTo(ymStr) <= 0)
                        .collect(Collectors.toList());
                List<UtilityRecord> subUtil = allUtilities.stream()
                        .filter(u -> u.getBillingMonth() != null && u.getBillingMonth().compareTo(ymStr) <= 0)
                        .collect(Collectors.toList());
                List<Incident> subInc = incidents.stream()
                        .filter(inc -> inc.getCreatedAt() == null || !inc.getCreatedAt().toLocalDate().isAfter(endOfM))
                        .collect(Collectors.toList());
                CoreEvaluation pastEval = evaluateAt(room, subInv, subUtil, subInc, activeContract, ymStr, endOfM, false);
                monthlyTrend.add(new HealthTrendPointResponse(ymStr, label, pastEval.totalScore));
            }
        }

        int firstScore = monthlyTrend.isEmpty() ? eval.totalScore : monthlyTrend.get(0).getScore();
        int scoreDelta = eval.totalScore - firstScore;
        String trend;
        if (scoreDelta > 0) {
            trend = "UP";
        } else if (scoreDelta < 0) {
            trend = "DOWN";
        } else if (eval.openIncidentCount > 0 || eval.overdueCount > 0 || room.getStatus() == RoomStatus.NEEDS_ATTENTION) {
            trend = "DOWN";
            scoreDelta = -(100 - eval.totalScore == 0 ? 5 : Math.min(35, 100 - eval.totalScore));
        } else if (!invoices.isEmpty() && invoices.get(0).getStatus() == InvoiceStatus.PAID) {
            trend = "UP";
            scoreDelta = 4;
        } else {
            trend = "STABLE";
        }

        // Tenant name resolution
        String tenantName = activeContract != null && activeContract.getTenant() != null
                ? activeContract.getTenant().getFullName()
                : null;
        if (tenantName == null) {
            tenantName = invoices.stream()
                    .filter(i -> i.getTenant() != null)
                    .map(i -> i.getTenant().getFullName())
                    .findFirst()
                    .orElse(null);
        }
        if (tenantName == null && bookingRequestRepository != null) {
            tenantName = bookingRequestRepository
                    .findFirstByRoomIdAndRequestTypeAndStatusOrderByUpdatedAtDesc(
                            room.getId(),
                            BookingRequest.RequestType.BOOKING,
                            BookingRequest.Status.APPROVED
                    )
                    .map(BookingRequest::getTenantName)
                    .orElse(null);
        }

        // Rating aligned with Figma: GOOD 80-100, WARNING 60-79, RISK 0-59
        String ratingLevel;
        String ratingLabel;
        if (eval.totalScore >= 80) {
            ratingLevel = "GOOD";
            ratingLabel = "Tốt";
        } else if (eval.totalScore >= 60) {
            ratingLevel = "WARNING";
            ratingLabel = "Cần chú ý";
        } else {
            ratingLevel = "RISK";
            ratingLabel = "Rủi ro cao";
        }

        List<HealthFactorResponse> factors = List.of(
                new HealthFactorResponse(
                        "Tình trạng & Sự cố",
                        eval.incidentScore,
                        40,
                        40,
                        factorStatus(eval.incidentScore, 40),
                        eval.incidentDetail
                ),
                new HealthFactorResponse(
                        "Thanh toán đúng hạn",
                        eval.paymentScore,
                        30,
                        30,
                        factorStatus(eval.paymentScore, 30),
                        eval.paymentDetail
                ),
                new HealthFactorResponse(
                        "Ổn định điện nước",
                        eval.utilityScore,
                        15,
                        15,
                        factorStatus(eval.utilityScore, 15),
                        eval.utilityDetail
                ),
                new HealthFactorResponse(
                        "Hợp đồng & Vận hành",
                        eval.contractScore,
                        15,
                        15,
                        factorStatus(eval.contractScore, 15),
                        eval.contractDetail
                )
        );

        // 3 normalized factors (0-100) for Figma Room Health Detail screen
        int paymentPct = (int) Math.round(eval.paymentScore * 100.0 / 30.0);
        int contractPct = (int) Math.round(eval.contractScore * 100.0 / 15.0);
        int roomCondPct = (int) Math.round((eval.incidentScore + eval.utilityScore) * 100.0 / 55.0);
        List<HealthFactorResponse> summaryFactors = List.of(
                new HealthFactorResponse(
                        "Lịch sử thanh toán",
                        paymentPct,
                        100,
                        30,
                        factorStatus(paymentPct, 100),
                        eval.paymentDetail
                ),
                new HealthFactorResponse(
                        "Tình trạng hợp đồng",
                        contractPct,
                        100,
                        15,
                        factorStatus(contractPct, 100),
                        eval.contractDetail
                ),
                new HealthFactorResponse(
                        "Tình trạng phòng",
                        roomCondPct,
                        100,
                        55,
                        factorStatus(roomCondPct, 100),
                        eval.incidentDetail
                )
        );

        return new RoomHealthScoreResponse(
                room.getId(),
                room.getRoomCode(),
                room.getProperty().getId(),
                room.getProperty().getName(),
                room.getStatus(),
                tenantName,
                eval.totalScore,
                ratingLevel,
                ratingLabel,
                trend,
                scoreDelta,
                LocalDate.now().format(DISPLAY_DATE),
                factors,
                summaryFactors,
                monthlyTrend,
                eval.suggestedActions,
                eval.deductions,
                eval.recommendations,
                FORMULA_SUMMARY
        );
    }

    private CoreEvaluation evaluateAt(
            Room room,
            List<Invoice> invoices,
            List<UtilityRecord> utilities,
            List<Incident> incidents,
            Contract activeContract,
            String targetMonth,
            LocalDate today,
            boolean buildNarrative) {

        List<String> deductions = new ArrayList<>();
        List<String> recommendations = new ArrayList<>();
        List<HealthActionResponse> suggestedActions = new ArrayList<>();

        // 1. Tình trạng phòng & Sự cố/Hư hỏng (40đ)
        int incidentScore = 40;
        int openIncidentCount = 0;
        String firstOpenIncidentTitle = null;
        for (Incident inc : incidents) {
            if (inc.getStatus() != Incident.Status.DONE) {
                openIncidentCount++;
                if (firstOpenIncidentTitle == null) {
                    firstOpenIncidentTitle = inc.getTitle();
                }
                int penalty = switch (inc.getPriority()) {
                    case URGENT -> 15;
                    case HIGH -> 10;
                    case MEDIUM -> 6;
                    case LOW -> 3;
                };
                incidentScore -= penalty;
                if (buildNarrative) {
                    deductions.add("Hư hỏng/Sự cố (" + inc.getPriority().name() + ", -" + penalty + "đ): " + inc.getTitle());
                    recommendations.add("Kiểm tra thực tế và xử lý sự cố \"" + inc.getTitle() + "\" cho phòng " + room.getRoomCode());
                }
            }
        }
        if (openIncidentCount == 0 && room.getStatus() == RoomStatus.NEEDS_ATTENTION) {
            incidentScore -= 15;
            if (buildNarrative) {
                deductions.add("Phòng đang được đánh dấu Cần chú ý / có vấn đề cần kiểm tra (-15đ)");
                recommendations.add("Kiểm tra thực tế phòng " + room.getRoomCode() + " và khắc phục sự cố trước kỳ thu mới");
            }
        }
        incidentScore = Math.max(0, Math.min(40, incidentScore));

        String incidentDetail;
        if (openIncidentCount > 0) {
            incidentDetail = "Có " + openIncidentCount + " sự cố/hư hỏng chưa hoàn tất"
                    + (firstOpenIncidentTitle != null ? (" (" + firstOpenIncidentTitle + ")") : "");
        } else if (room.getStatus() == RoomStatus.NEEDS_ATTENTION) {
            incidentDetail = "Phòng ở trạng thái Cần chú ý";
        } else {
            incidentDetail = "Phòng nguyên trạng, không có báo cáo hư hỏng/sự cố";
        }

        // 2. Thanh toán đúng hạn (30đ)
        int paymentScore;
        String paymentDetail;
        int overdueCount = 0;
        if (invoices.isEmpty()) {
            paymentScore = 30;
            paymentDetail = "Chưa phát sinh công nợ quá hạn (mặc định 30/30)";
        } else {
            paymentScore = 30;
            int partialCount = 0;
            int unpaidNotDueCount = 0;
            long maxOverdueDays = 0;

            for (Invoice inv : invoices) {
                boolean hasRemaining = inv.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0;
                boolean isOverdue = hasRemaining && (inv.getDueDate().isBefore(today) || inv.getStatus() == InvoiceStatus.OVERDUE);
                if (isOverdue) {
                    overdueCount++;
                    paymentScore -= 10;
                    long days = Math.max(1, ChronoUnit.DAYS.between(inv.getDueDate(), today));
                    if (days > maxOverdueDays) {
                        maxOverdueDays = days;
                    }
                } else if (hasRemaining && inv.getPaidAmount().compareTo(BigDecimal.ZERO) > 0) {
                    partialCount++;
                    paymentScore -= 4;
                } else if (hasRemaining) {
                    unpaidNotDueCount++;
                    paymentScore -= 2;
                }
            }

            if (maxOverdueDays > 15) {
                paymentScore -= 6;
            }
            paymentScore = Math.max(0, Math.min(30, paymentScore));

            if (buildNarrative) {
                if (overdueCount > 0) {
                    deductions.add("Có " + overdueCount + " hóa đơn quá hạn (trễ tối đa " + maxOverdueDays + " ngày)");
                    recommendations.add("Nhắc nhở thanh toán và đối chiếu công nợ ngay cho phòng " + room.getRoomCode());
                    suggestedActions.add(new HealthActionResponse(
                            "Gửi nhắc thanh toán hóa đơn phòng " + room.getRoomCode(),
                            "Ưu tiên cao · " + overdueCount + " hóa đơn quá hạn",
                            "REMIND_PAYMENT"
                    ));
                }
                if (partialCount > 0) {
                    deductions.add("Có " + partialCount + " hóa đơn mới thanh toán một phần");
                    recommendations.add("Theo dõi phần tiền còn thiếu của các hóa đơn đã thu một phần");
                }
            }
            if (overdueCount == 0 && partialCount == 0 && unpaidNotDueCount == 0) {
                paymentDetail = "Thanh toán đầy đủ và đúng hạn toàn bộ " + invoices.size() + " hóa đơn";
            } else {
                paymentDetail = overdueCount + " quá hạn, " + partialCount + " trả 1 phần, " + unpaidNotDueCount + " chờ thu";
            }
        }

        if (buildNarrative && (openIncidentCount > 0 || room.getStatus() == RoomStatus.NEEDS_ATTENTION)) {
            suggestedActions.add(new HealthActionResponse(
                    firstOpenIncidentTitle != null
                            ? "Lên lịch kiểm tra & xử lý: " + firstOpenIncidentTitle
                            : "Kiểm tra tình trạng phòng " + room.getRoomCode(),
                    openIncidentCount > 0 ? (openIncidentCount + " sự cố đang mở") : "Cần kiểm tra sớm",
                    "HANDLE_INCIDENT"
            ));
        }

        // 3. Ổn định điện nước & ghi nhận định kỳ (15đ)
        int utilityScore;
        String utilityDetail;
        if (room.getStatus() == RoomStatus.VACANT || room.getStatus() == RoomStatus.MAINTENANCE || utilities.isEmpty()) {
            utilityScore = 15;
            utilityDetail = "Chưa ghi nhận bất thường điện nước (mặc định 15/15)";
        } else {
            utilityScore = 15;
            UtilityRecord latest = utilities.get(0);
            if ((room.getStatus() == RoomStatus.OCCUPIED || room.getStatus() == RoomStatus.EXPIRING_SOON)
                    && latest.getBillingMonth().compareTo(targetMonth) < 0) {
                utilityScore -= 5;
                if (buildNarrative) {
                    deductions.add("Chưa ghi chỉ số điện nước kỳ " + targetMonth + " (mới nhất: " + latest.getBillingMonth() + ")");
                    recommendations.add("Chốt chỉ số điện nước kỳ " + targetMonth + " trước khi lập hóa đơn");
                    suggestedActions.add(new HealthActionResponse(
                            "Chốt chỉ số điện nước kỳ " + targetMonth,
                            "Chưa ghi số tháng hiện tại",
                            "RECORD_UTILITY"
                    ));
                }
            }

            if (utilities.size() >= 2) {
                UtilityRecord prev = utilities.get(1);
                boolean electricSpike = isSpikeOver50Percent(prev.getElectricUsage(), latest.getElectricUsage());
                boolean waterSpike = isSpikeOver50Percent(prev.getWaterUsage(), latest.getWaterUsage());
                if (electricSpike || waterSpike) {
                    utilityScore -= 6;
                    if (buildNarrative) {
                        deductions.add("Tiêu thụ điện/nước kỳ " + latest.getBillingMonth() + " tăng đột biến > 50%");
                        recommendations.add("Kiểm tra rò rỉ nước hoặc thiết bị tiêu thụ điện bất thường");
                    }
                }
            }

            if (Boolean.TRUE.equals(latest.getIsAdjustment())) {
                utilityScore -= 4;
                if (buildNarrative) {
                    deductions.add("Có điều chỉnh chỉ số đồng hồ cần theo dõi");
                }
            }

            utilityScore = Math.max(0, Math.min(15, utilityScore));
            utilityDetail = "Kỳ gần nhất " + latest.getBillingMonth()
                    + ": " + latest.getElectricUsage().stripTrailingZeros().toPlainString() + " kWh, "
                    + latest.getWaterUsage().stripTrailingZeros().toPlainString() + " m³";
        }

        // 4. Hợp đồng & vận hành (15đ)
        int contractScore;
        String contractDetail;
        String endSuffix = activeContract != null && activeContract.getEndDate() != null
                ? " đến " + activeContract.getEndDate().format(DISPLAY_DATE)
                : "";
        switch (room.getStatus()) {
            case VACANT -> {
                contractScore = 15;
                contractDetail = "Phòng trống sẵn sàng bàn giao (15/15)";
            }
            case MAINTENANCE -> {
                contractScore = 15;
                contractDetail = "Phòng đang bảo trì định kỳ";
            }
            case OCCUPIED -> {
                contractScore = 15;
                contractDetail = activeContract != null
                        ? ("Còn hiệu lực" + endSuffix)
                        : "Phòng đang thuê ổn định";
            }
            case EXPIRING_SOON -> {
                contractScore = 10;
                contractDetail = "Hợp đồng sắp hết hạn" + endSuffix;
                if (buildNarrative) {
                    deductions.add("Hợp đồng phòng " + room.getRoomCode() + " sắp hết hạn");
                    recommendations.add("Trao đổi với người thuê để ký gia hạn hợp đồng kịp thời");
                    suggestedActions.add(new HealthActionResponse(
                            "Trao đổi gia hạn hợp đồng sớm",
                            activeContract != null && activeContract.getEndDate() != null
                                    ? ("Hết hạn " + activeContract.getEndDate().format(DISPLAY_DATE))
                                    : "Hợp đồng sắp đến hạn",
                            "RENEW_CONTRACT"
                    ));
                }
            }
            case NEEDS_ATTENTION -> {
                contractScore = 5;
                contractDetail = "Phòng ở trạng thái Cần chú ý";
                if (buildNarrative) {
                    deductions.add("Trạng thái phòng đang đánh dấu Cần chú ý");
                }
            }
            default -> {
                contractScore = 15;
                contractDetail = "Ổn định";
            }
        }
        if (overdueCount >= 2) {
            contractScore -= 5;
            if (buildNarrative) {
                deductions.add("Rủi ro công nợ kéo dài từ " + overdueCount + " kỳ hóa đơn");
                recommendations.add("Lập kế hoạch thu hồi công nợ hoặc làm việc trực tiếp với người thuê");
            }
        }
        contractScore = Math.max(0, Math.min(15, contractScore));

        int totalScore = Math.max(0, Math.min(100, incidentScore + paymentScore + utilityScore + contractScore));

        if (buildNarrative && recommendations.isEmpty()) {
            recommendations.add(totalScore == 100
                    ? "Phòng đạt điểm chuẩn 100/100; đối chiếu tình trạng phòng nếu phát sinh hư hỏng từ người thuê."
                    : "Duy trì lịch ghi chỉ số điện nước và thu tiền đúng hạn như hiện tại");
        }
        if (buildNarrative && suggestedActions.isEmpty()) {
            suggestedActions.add(new HealthActionResponse(
                    "Tiếp tục theo dõi định kỳ phòng " + room.getRoomCode(),
                    "Chốt điện nước đúng kỳ và kiểm tra lịch thanh toán",
                    "RECORD_UTILITY"
            ));
        }

        return new CoreEvaluation(
                incidentScore, paymentScore, utilityScore, contractScore, totalScore,
                openIncidentCount, overdueCount,
                incidentDetail, paymentDetail, utilityDetail, contractDetail,
                deductions, recommendations, suggestedActions
        );
    }

    private Contract resolveActiveContract(Long roomId) {
        if (contractRepository == null || roomId == null) {
            return null;
        }
        return contractRepository
                .findFirstByRoomIdAndStatusInOrderByActivatedAtDescCreatedAtDesc(
                        roomId, List.of(ContractStatus.ACTIVE, ContractStatus.SIGNED))
                .orElse(null);
    }

    private YearMonth parseMonthOrNow(String month) {
        if (month == null || month.isBlank()) {
            return YearMonth.now();
        }
        try {
            return YearMonth.parse(month.trim());
        } catch (Exception ex) {
            throw new RuntimeException("Kỳ đánh giá phải có định dạng YYYY-MM");
        }
    }

    private boolean isSpikeOver50Percent(BigDecimal previous, BigDecimal current) {
        if (previous == null || current == null || previous.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        return current.compareTo(previous.multiply(new BigDecimal("1.5"))) > 0;
    }

    private String factorStatus(int score, int max) {
        double ratio = max == 0 ? 1.0 : (double) score / max;
        if (ratio >= 0.8) return "GOOD";
        if (ratio >= 0.6) return "WARNING";
        return "RISK";
    }

    private record CoreEvaluation(
            int incidentScore,
            int paymentScore,
            int utilityScore,
            int contractScore,
            int totalScore,
            int openIncidentCount,
            int overdueCount,
            String incidentDetail,
            String paymentDetail,
            String utilityDetail,
            String contractDetail,
            List<String> deductions,
            List<String> recommendations,
            List<HealthActionResponse> suggestedActions
    ) {}
}
