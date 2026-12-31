package com.bebone.distribution.consignment;

import com.bebone.catalog.InventoryUomService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.distribution.common.DistributionAuditService;
import com.bebone.distribution.common.DistributionReference;
import com.bebone.distribution.fulfilment.FulfilmentTask;
import com.bebone.distribution.fulfilment.FulfilmentTaskLine;
import com.bebone.distribution.fulfilment.FulfilmentTaskLineRepository;
import com.bebone.distribution.fulfilment.FulfilmentTaskRepository;
import com.bebone.inventory.IdempotencyService;
import com.bebone.inventory.StockBalance;
import com.bebone.inventory.StockBalanceRepository;
import com.bebone.inventory.StockLedgerService;
import com.bebone.inventory.StockMovement;
import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseRepository;
import com.bebone.sales.order.SalesOrder;
import com.bebone.sales.order.SalesOrderLine;
import com.bebone.sales.order.SalesOrderLineRepository;
import com.bebone.sales.order.SalesOrderRepository;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PermissionGuard;
import com.bebone.users.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
public class ConsignmentService {
    private final ConsignmentRepository consignments;
    private final ConsignmentLineRepository consignmentLines;
    private final FulfilmentTaskRepository tasks;
    private final FulfilmentTaskLineRepository taskLines;
    private final SalesOrderRepository salesOrders;
    private final SalesOrderLineRepository salesOrderLines;
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final WarehouseRepository warehouses;
    private final UserRepository users;
    private final PermissionGuard permissions;
    private final DistributionAuditService audit;
    private final StockLedgerService ledger;
    private final StockBalanceRepository balances;
    private final InventoryUomService uomService;
    private final IdempotencyService idempotency;

    public ConsignmentService(ConsignmentRepository consignments, ConsignmentLineRepository consignmentLines,
                              FulfilmentTaskRepository tasks, FulfilmentTaskLineRepository taskLines,
                              SalesOrderRepository salesOrders, SalesOrderLineRepository salesOrderLines,
                              ProductRepository products, UnitOfMeasureRepository units,
                              WarehouseRepository warehouses, UserRepository users,
                              PermissionGuard permissions, DistributionAuditService audit,
                              StockLedgerService ledger, StockBalanceRepository balances,
                              InventoryUomService uomService, IdempotencyService idempotency) {
        this.consignments = consignments; this.consignmentLines = consignmentLines; this.tasks = tasks;
        this.taskLines = taskLines; this.salesOrders = salesOrders; this.salesOrderLines = salesOrderLines;
        this.products = products; this.units = units; this.warehouses = warehouses; this.users = users;
        this.permissions = permissions; this.audit = audit; this.ledger = ledger; this.balances = balances;
        this.uomService = uomService; this.idempotency = idempotency;
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public ConsignmentDtos.ConsignmentResponse create(ConsignmentDtos.CreateConsignmentRequest request) {
        SalesOrder order = salesOrders.findById(request.salesOrderId())
                .orElseThrow(() -> new NotFoundException("Sales order not found"));
        if (order.getStatus() != SalesOrder.Status.APPROVED && order.getStatus() != SalesOrder.Status.PARTIALLY_FULFILLED) {
            throw new ConflictException("Only approved sales orders can be consigned");
        }
        Warehouse warehouse = warehouses.findById(request.warehouseId())
                .orElseThrow(() -> new NotFoundException("Warehouse not found"));
        if (!warehouse.isActive()) throw new ConflictException("Warehouse is inactive");
        if (!Objects.equals(order.getWarehouseId(), warehouse.getId())) {
            throw new ConflictException("Consignment warehouse must match the sales order warehouse");
        }
        requireOperateWarehouse(warehouse.getId());
        FulfilmentTask task = null;
        if (request.fulfilmentTaskId() != null) {
            task = tasks.findById(request.fulfilmentTaskId())
                    .orElseThrow(() -> new NotFoundException("Fulfilment task not found"));
            if (!Objects.equals(task.getSalesOrderId(), order.getId())) throw new ConflictException("Fulfilment task does not belong to order");
            if (!Objects.equals(task.getWarehouseId(), warehouse.getId())) throw new ConflictException("Fulfilment task warehouse mismatch");
            if (task.getStatus() == FulfilmentTask.Status.CANCELLED) throw new ConflictException("Cancelled fulfilment task cannot be consigned");
        }
        Consignment consignment = new Consignment(DistributionReference.generate("CON"), order.getId(), warehouse.getId(),
                request.fulfilmentTaskId(), trim(request.carrierName()), trim(request.vehicleReference()),
                trim(request.driverName()), trim(request.driverContact()), trim(request.destinationAddress()),
                trim(request.dispatchNotes()), actorId());
        Map<Long, SalesOrderLine> orderLines = order.getLines().stream().collect(Collectors.toMap(SalesOrderLine::getId, l -> l));
        Set<Long> seen = new HashSet<>();
        for (ConsignmentDtos.LineRequest lineReq : request.lines()) {
            if (!seen.add(lineReq.salesOrderLineId())) throw new IllegalArgumentException("Duplicate sales order line in consignment");
            SalesOrderLine soLine = orderLines.get(lineReq.salesOrderLineId());
            if (soLine == null) throw new ConflictException("Sales order line does not belong to the selected order");
            BigDecimal qty = lineReq.quantity();
            if (qty.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("Quantity must be greater than zero");
            BigDecimal alreadyConsigned = consignments.sumAllocatedForOrderLine(order.getId(), soLine.getId());
            BigDecimal remaining = soLine.getOrderedQuantity().subtract(soLine.getFulfilledQuantity()).subtract(alreadyConsigned);
            if (qty.compareTo(remaining) > 0) {
                throw new ConflictException("Consignment quantity exceeds remaining order quantity for line " + soLine.getId());
            }
            FulfilmentTaskLine taskLine = null;
            if (lineReq.fulfilmentTaskLineId() != null) {
                taskLine = taskLines.findById(lineReq.fulfilmentTaskLineId())
                        .orElseThrow(() -> new NotFoundException("Fulfilment task line not found"));
                Long owningTaskId = taskLine.getTask() == null ? null : taskLine.getTask().getId();
                if (request.fulfilmentTaskId() == null || !request.fulfilmentTaskId().equals(owningTaskId)) {
                    throw new ConflictException("Fulfilment task line does not belong to consignment task");
                }
                if (!Objects.equals(taskLine.getSalesOrderLineId(), soLine.getId())) {
                    throw new ConflictException("Fulfilment task line does not match sales order line");
                }
                if (qty.compareTo(taskLine.remainingToDispatch()) > 0) {
                    throw new ConflictException("Consignment quantity exceeds packed/remaining dispatch quantity for task line " + taskLine.getId());
                }
            }
            ConsignmentLine cl = new ConsignmentLine(lineReq.fulfilmentTaskLineId(), soLine.getId(),
                    soLine.getProductId(), soLine.getUnitOfMeasureId(), qty, trim(lineReq.notes()));
            consignment.addLine(cl);
        }
        if (request.carrierName() != null || request.vehicleReference() != null || request.driverName() != null) {
            consignment.markReady();
        }
        Consignment saved = consignments.saveAndFlush(consignment);
        audit.record("CONSIGNMENT", saved.getId(), saved.getConsignmentNumber(), "CREATED", "Consignment created");
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('distribution:read')")
    @Transactional(readOnly = true)
    public PageResponse<ConsignmentDtos.ConsignmentResponse> list(Consignment.Status status, Long warehouseId,
                                                                  Long salesOrderId, Pageable pageable) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Specification<Consignment> spec = (root, q, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (warehouseId != null) predicates.add(cb.equal(root.get("warehouseId"), warehouseId));
            if (salesOrderId != null) predicates.add(cb.equal(root.get("salesOrderId"), salesOrderId));
            if (!accessible.isEmpty()) predicates.add(root.get("warehouseId").in(accessible));
            else predicates.add(cb.disjunction());
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<Consignment> page = consignments.findAll(spec, pageable);
        return PageResponse.of(page.map(this::toResponse));
    }

    @PreAuthorize("@permissions.has('distribution:read')")
    @Transactional(readOnly = true)
    public ConsignmentDtos.ConsignmentResponse get(Long id) {
        Consignment consignment = requireConsignment(id);
        requireWarehouseRead(consignment.getWarehouseId());
        return toResponse(consignment);
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public ConsignmentDtos.ConsignmentResponse markReady(Long id) {
        Consignment consignment = requireConsignment(id);
        requireOperateWarehouse(consignment.getWarehouseId());
        if (consignment.getStatus() != Consignment.Status.DRAFT) throw new ConflictException("Only draft consignments can be marked ready");
        if (consignment.getLines().isEmpty()) throw new ConflictException("Consignment must have lines");
        consignment.markReady();
        audit.record("CONSIGNMENT", consignment.getId(), consignment.getConsignmentNumber(), "READY_FOR_DISPATCH", "Consignment marked ready");
        return toResponse(consignment);
    }

    @PreAuthorize("@permissions.has('distribution:dispatch')")
    public ConsignmentDtos.ConsignmentResponse dispatch(Long id, ConsignmentDtos.DispatchRequest request, String idempotencyKey) {
        Consignment consignment = requireConsignment(id);
        requireOperateWarehouse(consignment.getWarehouseId());
        if (consignment.getStatus() == Consignment.Status.DISPATCHED || consignment.getStatus() == Consignment.Status.IN_TRANSIT
                || consignment.getStatus() == Consignment.Status.PARTIALLY_DELIVERED || consignment.getStatus() == Consignment.Status.DELIVERED
                || consignment.getStatus() == Consignment.Status.CLOSED) {
            // idempotent retry: if same key was used for this dispatch, return existing
            String existingRef = (request != null && request.dispatchReference() != null && !request.dispatchReference().isBlank())
                    ? request.dispatchReference().trim() : consignment.getConsignmentNumber();
            java.util.Optional<String> existing = idempotency.findExistingResult(idempotencyKey, "CONSIGNMENT_DISPATCH",
                    Map.of("consignmentId", id, "dispatchReference", existingRef));
            if (existing.isPresent()) return toResponse(consignment);
            throw new ConflictException("Consignment is already dispatched");
        }
        if (!(consignment.getStatus() == Consignment.Status.DRAFT || consignment.getStatus() == Consignment.Status.READY_FOR_DISPATCH)) {
            throw new ConflictException("Only draft or ready consignments can be dispatched");
        }
        if (consignment.getLines().isEmpty()) throw new ConflictException("Consignment has no lines");
        SalesOrder order = salesOrders.findById(consignment.getSalesOrderId()).orElseThrow(() -> new NotFoundException("Sales order not found"));
        if (order.getStatus() != SalesOrder.Status.APPROVED && order.getStatus() != SalesOrder.Status.PARTIALLY_FULFILLED) {
            throw new ConflictException("Sales order is not approved for dispatch");
        }

        // lock balances for all products in this consignment
        List<StockLedgerService.BalanceKey> keys = new ArrayList<>();
        for (ConsignmentLine line : consignment.getLines()) {
            keys.add(new StockLedgerService.BalanceKey(line.getProductId(), consignment.getWarehouseId(), null));
        }
        Map<StockLedgerService.BalanceKey, StockBalance> locked = ledger.lockBalances(keys);

        String dispatchRef = (request != null && request.dispatchReference() != null && !request.dispatchReference().isBlank())
                ? request.dispatchReference().trim() : consignment.getConsignmentNumber();
        // Register idempotency before posting stock movements to prevent duplicate issues on retry.
        idempotency.register(idempotencyKey, "CONSIGNMENT_DISPATCH", Map.of("consignmentId", id, "dispatchReference", dispatchRef), consignment.getConsignmentNumber());

        // post one ISSUE per line (ledger generates its own references) but all in same TX
        for (ConsignmentLine line : consignment.getLines()) {
            if (line.getDispatchedQuantity().compareTo(BigDecimal.ZERO) > 0) {
                throw new ConflictException("Consignment line already dispatched: " + line.getId());
            }
            // validate no over-allocation against order remaining including other dispatched consignments
            SalesOrderLine soLine = salesOrderLines.findById(line.getSalesOrderLineId())
                    .orElseThrow(() -> new NotFoundException("Sales order line not found"));
            // compute dispatched by other consignments
            BigDecimal dispatchedElsewhere = consignmentLines.findByConsignment_Id(consignment.getId()).stream()
                    .filter(l -> Objects.equals(l.getSalesOrderLineId(), soLine.getId()) && !Objects.equals(l.getId(), line.getId()))
                    .map(ConsignmentLine::getDispatchedQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            // also count other consignments' dispatched qty for same order line
            BigDecimal otherConsignmentDispatched = consignments.findBySalesOrderId(order.getId()).stream()
                    .filter(c -> !Objects.equals(c.getId(), consignment.getId()) && c.getStatus() != Consignment.Status.CANCELLED)
                    .flatMap(c -> c.getLines().stream())
                    .filter(l -> Objects.equals(l.getSalesOrderLineId(), soLine.getId()))
                    .map(ConsignmentLine::getDispatchedQuantity)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal remaining = soLine.getOrderedQuantity().subtract(otherConsignmentDispatched).subtract(dispatchedElsewhere);
            if (line.getQuantity().compareTo(remaining) > 0) {
                throw new ConflictException("Dispatch quantity exceeds remaining order quantity for line " + soLine.getId());
            }

            Product product = products.findById(line.getProductId()).orElseThrow(() -> new NotFoundException("Product not found"));
            BigDecimal baseQty = uomService.toBaseQuantity(product.getId(), line.getUnitOfMeasureId(), line.getQuantity());
            StockLedgerService.Posting posting = StockLedgerService.Posting.of(
                            StockMovement.Type.ISSUE, line.getProductId(), consignment.getWarehouseId(),
                            baseQty.negate(), product.getBaseUomId(), dispatchRef,
                            "Dispatch " + consignment.getConsignmentNumber())
                    .withSourceUnit(line.getUnitOfMeasureId(), line.getQuantity());
            ledger.post(posting, locked);
            line.markDispatched();

            // update fulfilment task line dispatched qty if linked
            if (line.getFulfilmentTaskLineId() != null) {
                FulfilmentTaskLine taskLine = taskLines.findById(line.getFulfilmentTaskLineId())
                        .orElseThrow(() -> new NotFoundException("Fulfilment task line not found"));
                if (line.getQuantity().compareTo(taskLine.remainingToDispatch()) > 0) {
                    throw new ConflictException("Dispatch exceeds remaining packed quantity for task line " + taskLine.getId());
                }
                taskLine.dispatch(line.getQuantity());
            }
        }

        consignment.markDispatched(actorId(), dispatchRef);
        // update order fulfilment status
        updateOrderFulfilmentStatus(order);

        // mark task completed if fully dispatched
        if (consignment.getFulfilmentTaskId() != null) {
            FulfilmentTask task = tasks.findById(consignment.getFulfilmentTaskId()).orElse(null);
            if (task != null && task.getStatus() != FulfilmentTask.Status.CANCELLED) {
                boolean allDispatched = task.getLines().stream().allMatch(l -> l.remainingToDispatch().compareTo(BigDecimal.ZERO) == 0 && l.getPackedQuantity().compareTo(BigDecimal.ZERO) > 0);
                boolean noneRemaining = task.getLines().stream().allMatch(l -> l.remainingToDispatch().compareTo(BigDecimal.ZERO) == 0);
                if (allDispatched || (noneRemaining && task.getLines().stream().anyMatch(l -> l.getDispatchedQuantity().compareTo(BigDecimal.ZERO) > 0))) {
                    // if any line had shortages and was not fully packed, consider completed when no dispatch remains
                    boolean fullyDone = task.getLines().stream().allMatch(l -> l.remainingToDispatch().compareTo(BigDecimal.ZERO) == 0 && l.remainingToPack().compareTo(BigDecimal.ZERO) == 0 && l.remainingToPick().compareTo(BigDecimal.ZERO) == 0);
                    if (fullyDone) task.complete();
                }
            }
        }

        audit.record("CONSIGNMENT", consignment.getId(), consignment.getConsignmentNumber(), "DISPATCHED",
                "Consignment dispatched with reference " + dispatchRef);
        return toResponse(consignment);
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public ConsignmentDtos.ConsignmentResponse cancel(Long id, ConsignmentDtos.DecisionRequest request) {
        Consignment consignment = requireConsignment(id);
        requireOperateWarehouse(consignment.getWarehouseId());
        if (!(consignment.getStatus() == Consignment.Status.DRAFT || consignment.getStatus() == Consignment.Status.READY_FOR_DISPATCH)) {
            throw new ConflictException("Only draft or ready consignments can be cancelled");
        }
        String reason = request == null ? null : trim(request.reason());
        if (reason == null) throw new IllegalArgumentException("Cancel reason is required");
        consignment.cancel(actorId(), reason);
        audit.record("CONSIGNMENT", consignment.getId(), consignment.getConsignmentNumber(), "CANCELLED", reason);
        return toResponse(consignment);
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public ConsignmentDtos.ConsignmentResponse close(Long id, ConsignmentDtos.DecisionRequest request) {
        Consignment consignment = requireConsignment(id);
        requireOperateWarehouse(consignment.getWarehouseId());
        if (!(consignment.getStatus() == Consignment.Status.DELIVERED || consignment.getStatus() == Consignment.Status.FAILED
                || consignment.getStatus() == Consignment.Status.PARTIALLY_DELIVERED)) {
            throw new ConflictException("Only delivered/failed/partially delivered consignments can be closed");
        }
        String reason = request == null ? null : trim(request.reason());
        if (reason == null) throw new IllegalArgumentException("Close reason is required");
        consignment.close(actorId(), reason);
        audit.record("CONSIGNMENT", consignment.getId(), consignment.getConsignmentNumber(), "CLOSED", reason);
        return toResponse(consignment);
    }

    public void updateOrderFulfilmentStatus(SalesOrder order) {
        List<Consignment> orderConsignments = consignments.findBySalesOrderId(order.getId());
        Map<Long, BigDecimal> dispatchedByLine = new HashMap<>();
        for (Consignment c : orderConsignments) {
            if (c.getStatus() == Consignment.Status.CANCELLED) continue;
            for (ConsignmentLine l : c.getLines()) {
                dispatchedByLine.merge(l.getSalesOrderLineId(), l.getDispatchedQuantity(), BigDecimal::add);
            }
        }
        boolean any = false;
        boolean all = true;
        for (SalesOrderLine line : order.getLines()) {
            BigDecimal dispatched = dispatchedByLine.getOrDefault(line.getId(), BigDecimal.ZERO);
            BigDecimal delta = dispatched.subtract(line.getFulfilledQuantity());
            if (delta.compareTo(BigDecimal.ZERO) > 0) {
                line.fulfill(delta);
            }
            if (line.getFulfilledQuantity().compareTo(BigDecimal.ZERO) > 0) any = true;
            if (line.getFulfilledQuantity().compareTo(line.getOrderedQuantity()) < 0) all = false;
        }
        if (all && any) order.markFulfilled();
        else if (any && order.getStatus() == SalesOrder.Status.APPROVED) order.markPartiallyFulfilled();
        else if (any && order.getStatus() != SalesOrder.Status.FULFILLED) order.markPartiallyFulfilled();
    }

    Consignment requireConsignment(Long id) {
        return consignments.findById(id).orElseThrow(() -> new NotFoundException("Consignment not found"));
    }

    void requireOperateWarehouse(Long warehouseId) {
        if (!permissions.canOperateWarehouse(warehouseId)) throw new ForbiddenException("You do not have operating access to this warehouse");
    }
    void requireWarehouseRead(Long warehouseId) {
        if (!permissions.canAccessWarehouse(warehouseId)) throw new ForbiddenException("Warehouse is outside your assigned scope");
    }


    public ConsignmentDtos.ConsignmentResponse toResponse(Consignment consignment) {
        SalesOrder order = salesOrders.findById(consignment.getSalesOrderId()).orElse(null);
        Warehouse warehouse = warehouses.findById(consignment.getWarehouseId()).orElse(null);
        List<ConsignmentLine> lines = consignment.getLines();
        Map<Long, Product> productMap = products.findAllById(lines.stream().map(ConsignmentLine::getProductId).toList())
                .stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, String> uomCodes = units.findAllById(lines.stream().map(ConsignmentLine::getUnitOfMeasureId).toList())
                .stream().collect(Collectors.toMap(u -> u.getId(), u -> u.getCode()));
        List<ConsignmentDtos.LineResponse> lineResponses = lines.stream().map(l -> {
            Product p = productMap.get(l.getProductId());
            return new ConsignmentDtos.LineResponse(l.getId(), l.getFulfilmentTaskLineId(), l.getSalesOrderLineId(),
                    l.getProductId(), p == null ? null : p.getSku(), p == null ? null : p.getName(),
                    l.getUnitOfMeasureId(), uomCodes.get(l.getUnitOfMeasureId()),
                    l.getQuantity(), l.getDispatchedQuantity(), l.getDeliveredQuantity(),
                    l.outstandingDelivery(), l.getNotes());
        }).toList();
        return new ConsignmentDtos.ConsignmentResponse(consignment.getId(), consignment.getConsignmentNumber(),
                consignment.getSalesOrderId(), order == null ? null : order.getOrderNumber(),
                consignment.getWarehouseId(), warehouse == null ? null : warehouse.getCode(),
                consignment.getFulfilmentTaskId(), consignment.getStatus(),
                consignment.getCarrierName(), consignment.getVehicleReference(), consignment.getDriverName(),
                consignment.getDriverContact(), consignment.getDestinationAddress(), consignment.getDispatchNotes(),
                consignment.getDispatchReference(), consignment.getCreatedBy(), username(consignment.getCreatedBy()),
                consignment.getDispatchedBy(), username(consignment.getDispatchedBy()), consignment.getDispatchedAt(),
                consignment.getClosedBy(), username(consignment.getClosedBy()), consignment.getClosedAt(), consignment.getCloseReason(),
                consignment.getCancelledBy(), username(consignment.getCancelledBy()), consignment.getCancelledAt(), consignment.getCancelReason(),
                consignment.getCreatedAt(), consignment.getUpdatedAt(), lineResponses);
    }

    private String username(Long userId) {
        if (userId == null) return null;
        return users.findById(userId).map(u -> u.getUsername()).orElse(null);
    }
    private Long actorId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.userId();
        throw new ForbiddenException("Authentication required");
    }
    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
