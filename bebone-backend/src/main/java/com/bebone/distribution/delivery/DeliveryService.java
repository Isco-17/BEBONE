package com.bebone.distribution.delivery;

import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.distribution.common.DistributionAuditService;
import com.bebone.distribution.consignment.Consignment;
import com.bebone.distribution.consignment.ConsignmentLine;
import com.bebone.distribution.consignment.ConsignmentLineRepository;
import com.bebone.distribution.consignment.ConsignmentRepository;
import com.bebone.sales.order.SalesOrder;
import com.bebone.sales.order.SalesOrderRepository;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PermissionGuard;
import com.bebone.users.UserRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
public class DeliveryService {
    private final ConsignmentRepository consignments;
    private final ConsignmentLineRepository consignmentLines;
    private final DeliveryAttemptRepository attempts;
    private final ProofOfDeliveryRepository pods;
    private final ProductRepository products;
    private final SalesOrderRepository salesOrders;
    private final UserRepository users;
    private final PermissionGuard permissions;
    private final DistributionAuditService audit;

    public DeliveryService(ConsignmentRepository consignments, ConsignmentLineRepository consignmentLines,
                           DeliveryAttemptRepository attempts, ProofOfDeliveryRepository pods,
                           ProductRepository products, SalesOrderRepository salesOrders,
                           UserRepository users, PermissionGuard permissions, DistributionAuditService audit) {
        this.consignments = consignments; this.consignmentLines = consignmentLines; this.attempts = attempts;
        this.pods = pods; this.products = products; this.salesOrders = salesOrders; this.users = users;
        this.permissions = permissions; this.audit = audit;
    }

    @PreAuthorize("@permissions.has('distribution:deliver')")
    public DeliveryDtos.AttemptResponse recordAttempt(Long consignmentId, DeliveryDtos.CreateAttemptRequest request) {
        Consignment consignment = consignments.findById(consignmentId)
                .orElseThrow(() -> new NotFoundException("Consignment not found"));
        requireOperateWarehouse(consignment.getWarehouseId());
        if (!(consignment.getStatus() == Consignment.Status.DISPATCHED || consignment.getStatus() == Consignment.Status.IN_TRANSIT
                || consignment.getStatus() == Consignment.Status.PARTIALLY_DELIVERED || consignment.getStatus() == Consignment.Status.FAILED)) {
            throw new ConflictException("Consignment is not in a deliverable state");
        }
        validateStatusRules(request);
        int attemptNo = attempts.maxAttemptNumber(consignmentId) + 1;
        DeliveryAttempt attempt = new DeliveryAttempt(consignmentId, attemptNo, request.status(),
                request.attemptedAt(), trim(request.outcomeNotes()), trim(request.failureReason()),
                trim(request.recipientName()), trim(request.recipientReference()), actorId());
        Map<Long, ConsignmentLine> lineMap = consignment.getLines().stream().collect(Collectors.toMap(ConsignmentLine::getId, l -> l));
        Set<Long> seen = new HashSet<>();
        BigDecimal totalDelivered = BigDecimal.ZERO;
        for (DeliveryDtos.AttemptLineRequest lr : request.lines()) {
            if (!seen.add(lr.consignmentLineId())) throw new IllegalArgumentException("Duplicate consignment line in delivery attempt");
            ConsignmentLine line = lineMap.get(lr.consignmentLineId());
            if (line == null) throw new NotFoundException("Consignment line not found: " + lr.consignmentLineId());
            BigDecimal delivered = lr.deliveredQuantity() == null ? BigDecimal.ZERO : lr.deliveredQuantity();
            BigDecimal undelivered = lr.undeliveredQuantity() == null ? BigDecimal.ZERO : lr.undeliveredQuantity();
            if (delivered.compareTo(BigDecimal.ZERO) < 0 || undelivered.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Delivery quantities must not be negative");
            }
            if (delivered.compareTo(BigDecimal.ZERO) == 0 && undelivered.compareTo(BigDecimal.ZERO) == 0) {
                throw new IllegalArgumentException("Each line must record delivered or undelivered quantity");
            }
            BigDecimal outstanding = line.outstandingDelivery();
            if (delivered.add(undelivered).compareTo(outstanding) > 0) {
                throw new ConflictException("Delivered + undelivered exceeds outstanding quantity for line " + line.getId());
            }
            if (request.status() == DeliveryAttempt.Status.SUCCESSFUL && undelivered.compareTo(BigDecimal.ZERO) > 0) {
                throw new ConflictException("Successful delivery cannot include undelivered quantities");
            }
            if ((request.status() == DeliveryAttempt.Status.FAILED || request.status() == DeliveryAttempt.Status.REFUSED
                    || request.status() == DeliveryAttempt.Status.RESCHEDULED) && delivered.compareTo(BigDecimal.ZERO) > 0) {
                throw new ConflictException("Failed/refused/rescheduled attempt cannot record delivered quantities");
            }
            attempt.addLine(new DeliveryAttemptLine(line.getId(), delivered, undelivered, trim(lr.notes())));
            if (delivered.compareTo(BigDecimal.ZERO) > 0) {
                line.addDelivered(delivered);
                totalDelivered = totalDelivered.add(delivered);
            }
        }

        // Apply consignment status transitions
        if (request.status() == DeliveryAttempt.Status.SUCCESSFUL) {
            // all outstanding must be delivered
            boolean allDelivered = consignment.getLines().stream().allMatch(l -> l.outstandingDelivery().compareTo(BigDecimal.ZERO) == 0);
            if (!allDelivered) throw new ConflictException("Successful delivery requires all outstanding quantities to be delivered");
            consignment.markDelivered();
        } else if (request.status() == DeliveryAttempt.Status.PARTIAL) {
            if (totalDelivered.compareTo(BigDecimal.ZERO) <= 0) throw new ConflictException("Partial delivery must include delivered quantity");
            consignment.markPartiallyDelivered();
        } else if (request.status() == DeliveryAttempt.Status.FAILED || request.status() == DeliveryAttempt.Status.REFUSED) {
            consignment.markFailed();
        } else if (request.status() == DeliveryAttempt.Status.IN_PROGRESS || request.status() == DeliveryAttempt.Status.SCHEDULED
                || request.status() == DeliveryAttempt.Status.RESCHEDULED) {
            consignment.markInTransit();
        }

        DeliveryAttempt saved = attempts.saveAndFlush(attempt);

        ProofOfDelivery pod = null;
        if (request.proofOfDelivery() != null) {
            DeliveryDtos.PodRequest podReq = request.proofOfDelivery();
            pod = pods.saveAndFlush(new ProofOfDelivery(consignment.getId(), saved.getId(), podReq.evidenceType().trim(),
                    podReq.evidenceReference().trim(), trim(podReq.recipientName()), trim(podReq.recipientContact()),
                    podReq.capturedAt(), trim(podReq.notes()), actorId()));
        }

        audit.record("DELIVERY_ATTEMPT", saved.getId(), consignment.getConsignmentNumber(), "DELIVERY_ATTEMPT_RECORDED",
                "Attempt " + attemptNo + " recorded as " + request.status());
        if (pod != null) {
            audit.record("PROOF_OF_DELIVERY", pod.getId(), consignment.getConsignmentNumber(), "POD_CAPTURED",
                    "POD captured: " + pod.getEvidenceType());
        }

        // Update sales order status when fully delivered? keep as fulfilled/partially fulfilled based on dispatch;
        // delivery completion doesn't change stock (already dispatched). No extra order transition needed beyond dispatch.

        return toResponse(saved, consignment, pod);
    }

    @PreAuthorize("@permissions.has('distribution:read')")
    @Transactional(readOnly = true)
    public List<DeliveryDtos.AttemptResponse> listAttempts(Long consignmentId) {
        Consignment consignment = consignments.findById(consignmentId)
                .orElseThrow(() -> new NotFoundException("Consignment not found"));
        requireWarehouseRead(consignment.getWarehouseId());
        List<ProofOfDelivery> podList = pods.findByConsignmentIdOrderByCreatedAtAsc(consignmentId);
        Map<Long, ProofOfDelivery> podByAttempt = podList.stream()
                .filter(p -> p.getDeliveryAttemptId() != null)
                .collect(Collectors.toMap(ProofOfDelivery::getDeliveryAttemptId, p -> p, (a, b) -> a));
        return attempts.findByConsignmentIdOrderByAttemptNumberAsc(consignmentId).stream()
                .map(a -> toResponse(a, consignment, podByAttempt.get(a.getId())))
                .toList();
    }

    @PreAuthorize("@permissions.has('distribution:read')")
    @Transactional(readOnly = true)
    public List<DeliveryDtos.PodResponse> listPods(Long consignmentId) {
        Consignment consignment = consignments.findById(consignmentId)
                .orElseThrow(() -> new NotFoundException("Consignment not found"));
        requireWarehouseRead(consignment.getWarehouseId());
        return pods.findByConsignmentIdOrderByCreatedAtAsc(consignmentId).stream().map(this::toPodResponse).toList();
    }

    private void validateStatusRules(DeliveryDtos.CreateAttemptRequest request) {
        if (request.status() == DeliveryAttempt.Status.FAILED || request.status() == DeliveryAttempt.Status.REFUSED
                || request.status() == DeliveryAttempt.Status.RESCHEDULED) {
            if (request.failureReason() == null || request.failureReason().isBlank()) {
                throw new IllegalArgumentException("Failure reason is required for failed/refused/rescheduled attempts");
            }
        }
    }

    private DeliveryDtos.AttemptResponse toResponse(DeliveryAttempt attempt, Consignment consignment, ProofOfDelivery pod) {
        Map<Long, Product> productMap = products.findAllById(
                        consignment.getLines().stream().map(ConsignmentLine::getProductId).toList()).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, ConsignmentLine> clMap = consignment.getLines().stream().collect(Collectors.toMap(ConsignmentLine::getId, l -> l));
        List<DeliveryDtos.AttemptLineResponse> lines = attempt.getLines().stream().map(l -> {
            ConsignmentLine cl = clMap.get(l.getConsignmentLineId());
            Product p = cl == null ? null : productMap.get(cl.getProductId());
            return new DeliveryDtos.AttemptLineResponse(l.getId(), l.getConsignmentLineId(),
                    cl == null ? null : cl.getProductId(), p == null ? null : p.getSku(),
                    l.getDeliveredQuantity(), l.getUndeliveredQuantity(), l.getNotes());
        }).toList();
        return new DeliveryDtos.AttemptResponse(attempt.getId(), attempt.getConsignmentId(), attempt.getAttemptNumber(),
                attempt.getStatus(), attempt.getAttemptedAt(), attempt.getOutcomeNotes(), attempt.getFailureReason(),
                attempt.getRecipientName(), attempt.getRecipientReference(), username(attempt.getRecordedBy()),
                attempt.getCreatedAt(), lines, pod == null ? null : toPodResponse(pod));
    }

    private DeliveryDtos.PodResponse toPodResponse(ProofOfDelivery pod) {
        return new DeliveryDtos.PodResponse(pod.getId(), pod.getConsignmentId(), pod.getDeliveryAttemptId(),
                pod.getEvidenceType(), pod.getEvidenceReference(), pod.getRecipientName(), pod.getRecipientContact(),
                pod.getCapturedAt(), pod.getNotes(), username(pod.getRecordedBy()), pod.getCreatedAt());
    }

    private void requireWarehouseRead(Long warehouseId) {
        if (!permissions.canAccessWarehouse(warehouseId)) throw new ForbiddenException("Warehouse is outside your assigned scope");
    }
    private void requireOperateWarehouse(Long warehouseId) {
        if (!permissions.canOperateWarehouse(warehouseId)) throw new ForbiddenException("You do not have operating access to this warehouse");
    }
    private String username(Long userId) { return userId == null ? null : users.findById(userId).map(u -> u.getUsername()).orElse(null); }
    private Long actorId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.userId();
        throw new ForbiddenException("Authentication required");
    }
    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
