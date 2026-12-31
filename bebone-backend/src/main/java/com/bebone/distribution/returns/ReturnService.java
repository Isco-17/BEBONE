package com.bebone.distribution.returns;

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
import com.bebone.distribution.consignment.Consignment;
import com.bebone.distribution.consignment.ConsignmentLine;
import com.bebone.distribution.consignment.ConsignmentLineRepository;
import com.bebone.distribution.consignment.ConsignmentRepository;
import com.bebone.inventory.IdempotencyService;
import com.bebone.inventory.StockBalance;
import com.bebone.inventory.StockBalanceRepository;
import com.bebone.inventory.StockLedgerService;
import com.bebone.inventory.StockMovement;
import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseRepository;
import com.bebone.sales.customer.Customer;
import com.bebone.sales.customer.CustomerRepository;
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
public class ReturnService {
    private final ReturnCaseRepository returns;
    private final ReturnCaseLineRepository returnLines;
    private final SalesOrderRepository salesOrders;
    private final SalesOrderLineRepository salesOrderLines;
    private final ConsignmentRepository consignments;
    private final ConsignmentLineRepository consignmentLines;
    private final CustomerRepository customers;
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

    public ReturnService(ReturnCaseRepository returns, ReturnCaseLineRepository returnLines,
                         SalesOrderRepository salesOrders, SalesOrderLineRepository salesOrderLines,
                         ConsignmentRepository consignments, ConsignmentLineRepository consignmentLines,
                         CustomerRepository customers, ProductRepository products, UnitOfMeasureRepository units,
                         WarehouseRepository warehouses, UserRepository users, PermissionGuard permissions,
                         DistributionAuditService audit, StockLedgerService ledger, StockBalanceRepository balances,
                         InventoryUomService uomService, IdempotencyService idempotency) {
        this.returns = returns; this.returnLines = returnLines; this.salesOrders = salesOrders;
        this.salesOrderLines = salesOrderLines; this.consignments = consignments; this.consignmentLines = consignmentLines;
        this.customers = customers; this.products = products; this.units = units; this.warehouses = warehouses;
        this.users = users; this.permissions = permissions; this.audit = audit; this.ledger = ledger;
        this.balances = balances; this.uomService = uomService; this.idempotency = idempotency;
    }

    @PreAuthorize("@permissions.has('distribution:return')")
    public ReturnDtos.ReturnResponse create(ReturnDtos.CreateReturnRequest request) {
        SalesOrder order = salesOrders.findById(request.salesOrderId()).orElseThrow(() -> new NotFoundException("Sales order not found"));
        Warehouse warehouse = warehouses.findById(request.warehouseId()).orElseThrow(() -> new NotFoundException("Warehouse not found"));
        if (!warehouse.isActive()) throw new ConflictException("Warehouse is inactive");
        requireOperateWarehouse(warehouse.getId());
        if (!Objects.equals(order.getWarehouseId(), warehouse.getId())) throw new ConflictException("Return warehouse must match sales order warehouse");
        Consignment consignment = null;
        if (request.consignmentId() != null) {
            consignment = consignments.findById(request.consignmentId()).orElseThrow(() -> new NotFoundException("Consignment not found"));
            if (!Objects.equals(consignment.getSalesOrderId(), order.getId())) throw new ConflictException("Consignment does not belong to sales order");
        }
        ReturnCase rc = new ReturnCase(DistributionReference.generate("RTN"), order.getId(),
                request.consignmentId(), order.getCustomerId(), warehouse.getId(),
                request.reason().trim(), trim(request.notes()), actorId());
        Map<Long, SalesOrderLine> orderLines = order.getLines().stream().collect(Collectors.toMap(SalesOrderLine::getId, l -> l));
        for (ReturnDtos.LineRequest lr : request.lines()) {
            SalesOrderLine soLine = lr.salesOrderLineId() == null ? null : orderLines.get(lr.salesOrderLineId());
            if (lr.salesOrderLineId() != null && soLine == null) throw new ConflictException("Sales order line does not belong to order");
            Product product = products.findById(lr.productId()).orElseThrow(() -> new NotFoundException("Product not found"));
            if (soLine != null && !Objects.equals(soLine.getProductId(), product.getId())) {
                throw new ConflictException("Product does not match sales order line");
            }
            if (soLine != null && !Objects.equals(soLine.getUnitOfMeasureId(), lr.unitOfMeasureId())) {
                throw new ConflictException("Unit of measure must match sales order line");
            }
            if (lr.consignmentLineId() != null) {
                ConsignmentLine cl = consignmentLines.findById(lr.consignmentLineId())
                        .orElseThrow(() -> new NotFoundException("Consignment line not found"));
                if (consignment == null || cl.getConsignment() == null || !Objects.equals(cl.getConsignment().getId(), consignment.getId())) {
                    throw new ConflictException("Consignment line does not belong to consignment");
                }
                if (!Objects.equals(cl.getProductId(), lr.productId())) throw new ConflictException("Consignment line product mismatch");
            }
            rc.addLine(new ReturnCaseLine(lr.salesOrderLineId(), lr.consignmentLineId(), lr.productId(), lr.unitOfMeasureId(), lr.requestedQuantity()));
        }
        ReturnCase saved = returns.saveAndFlush(rc);
        audit.record("RETURN_CASE", saved.getId(), saved.getReturnNumber(), "CREATED", "Return case created");
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('distribution:read')")
    @Transactional(readOnly = true)
    public PageResponse<ReturnDtos.ReturnResponse> list(ReturnCase.Status status, Long warehouseId, Long salesOrderId, Pageable pageable) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Specification<ReturnCase> spec = (root, q, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (warehouseId != null) predicates.add(cb.equal(root.get("warehouseId"), warehouseId));
            if (salesOrderId != null) predicates.add(cb.equal(root.get("salesOrderId"), salesOrderId));
            if (!accessible.isEmpty()) predicates.add(root.get("warehouseId").in(accessible)); else predicates.add(cb.disjunction());
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<ReturnCase> page = returns.findAll(spec, pageable);
        return PageResponse.of(page.map(this::toResponse));
    }

    @PreAuthorize("@permissions.has('distribution:read')")
    @Transactional(readOnly = true)
    public ReturnDtos.ReturnResponse get(Long id) {
        ReturnCase rc = requireReturn(id);
        requireWarehouseRead(rc.getWarehouseId());
        return toResponse(rc);
    }

    @PreAuthorize("@permissions.has('distribution:return')")
    public ReturnDtos.ReturnResponse receive(Long id, ReturnDtos.ReceiveRequest request) {
        ReturnCase rc = requireReturn(id);
        requireOperateWarehouse(rc.getWarehouseId());
        if (!(rc.getStatus() == ReturnCase.Status.REQUESTED || rc.getStatus() == ReturnCase.Status.RECEIVED)) {
            throw new ConflictException("Return case is not in a receivable state");
        }
        Map<Long, ReturnCaseLine> map = rc.getLines().stream().collect(Collectors.toMap(ReturnCaseLine::getId, l -> l));
        for (ReturnDtos.ReceiveLineRequest lr : request.lines()) {
            ReturnCaseLine line = map.get(lr.returnCaseLineId());
            if (line == null) throw new NotFoundException("Return case line not found");
            if (line.getReceivedQuantity().add(lr.receivedQuantity()).compareTo(line.getRequestedQuantity()) > 0) {
                throw new ConflictException("Received quantity exceeds requested quantity for line " + line.getId());
            }
            line.receive(lr.receivedQuantity());
        }
        rc.markReceived(actorId());
        audit.record("RETURN_CASE", rc.getId(), rc.getReturnNumber(), "RECEIVED", "Return goods received");
        return toResponse(rc);
    }

    @PreAuthorize("@permissions.has('distribution:return')")
    public ReturnDtos.ReturnResponse inspect(Long id, ReturnDtos.InspectRequest request) {
        ReturnCase rc = requireReturn(id);
        requireOperateWarehouse(rc.getWarehouseId());
        if (!(rc.getStatus() == ReturnCase.Status.RECEIVED || rc.getStatus() == ReturnCase.Status.UNDER_INSPECTION)) {
            throw new ConflictException("Return case is not in an inspectable state");
        }
        Map<Long, ReturnCaseLine> map = rc.getLines().stream().collect(Collectors.toMap(ReturnCaseLine::getId, l -> l));
        boolean anyRestock = false;
        boolean anyRejected = false;
        for (ReturnDtos.InspectLineRequest lr : request.lines()) {
            ReturnCaseLine line = map.get(lr.returnCaseLineId());
            if (line == null) throw new NotFoundException("Return case line not found");
            if (line.getInspectedQuantity().add(lr.inspectedQuantity()).compareTo(line.getReceivedQuantity()) > 0) {
                throw new ConflictException("Inspected quantity exceeds received quantity for line " + line.getId());
            }
            if (lr.approvedRestockQuantity().compareTo(lr.inspectedQuantity()) > 0) {
                throw new ConflictException("Approved restock quantity cannot exceed inspected quantity");
            }
            if (lr.disposition() == ReturnCaseLine.Disposition.RESTOCK && lr.approvedRestockQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                throw new ConflictException("Restock disposition requires approved restock quantity");
            }
            if (lr.disposition() != ReturnCaseLine.Disposition.RESTOCK && lr.approvedRestockQuantity().compareTo(BigDecimal.ZERO) > 0) {
                throw new ConflictException("Only RESTOCK disposition may approve restock quantity");
            }
            line.inspect(lr.inspectedQuantity(), lr.disposition(), lr.approvedRestockQuantity(), trim(lr.conditionNotes()));
            if (lr.disposition() == ReturnCaseLine.Disposition.RESTOCK) anyRestock = true; else anyRejected = true;
        }
        // determine status
        boolean allInspected = rc.getLines().stream().allMatch(l -> l.getInspectedQuantity().compareTo(l.getReceivedQuantity()) == 0 && l.getReceivedQuantity().compareTo(BigDecimal.ZERO) > 0);
        boolean anyApproved = rc.getLines().stream().anyMatch(l -> l.getApprovedRestockQuantity().compareTo(BigDecimal.ZERO) > 0);
        boolean anyNonRestock = rc.getLines().stream().anyMatch(l -> l.getDisposition() != null && l.getDisposition() != ReturnCaseLine.Disposition.RESTOCK);
        if (allInspected && !anyApproved && anyNonRestock) rc.markRejected(actorId());
        else if (allInspected) rc.markAccepted(anyNonRestock || rc.getLines().stream().anyMatch(l -> l.getApprovedRestockQuantity().compareTo(l.getInspectedQuantity()) < 0), actorId());
        else rc.markUnderInspection(actorId());
        audit.record("RETURN_CASE", rc.getId(), rc.getReturnNumber(), "INSPECTED", "Return inspection recorded");
        return toResponse(rc);
    }

    @PreAuthorize("@permissions.has('distribution:return_post')")
    public ReturnDtos.ReturnResponse postToInventory(Long id, String idempotencyKey) {
        ReturnCase rc = requireReturn(id);
        requireOperateWarehouse(rc.getWarehouseId());
        if (rc.getStatus() == ReturnCase.Status.REQUESTED || rc.getStatus() == ReturnCase.Status.REJECTED || rc.getStatus() == ReturnCase.Status.CLOSED) {
            throw new ConflictException("Return case is not eligible for inventory posting");
        }
        java.util.Optional<String> existing = idempotency.findExistingResult(idempotencyKey, "RETURN_POST", Map.of("returnCaseId", id));
        if (existing.isPresent()) return toResponse(rc);
        List<ReturnCaseLine> postable = rc.getLines().stream()
                .filter(l -> l.getDisposition() == ReturnCaseLine.Disposition.RESTOCK)
                .filter(l -> l.getApprovedRestockQuantity().subtract(l.getPostedRestockQuantity()).compareTo(BigDecimal.ZERO) > 0)
                .toList();
        if (postable.isEmpty()) throw new ConflictException("No approved restockable quantity to post");
        idempotency.register(idempotencyKey, "RETURN_POST", Map.of("returnCaseId", id), rc.getReturnNumber());

        List<StockLedgerService.BalanceKey> keys = new ArrayList<>();
        for (ReturnCaseLine line : postable) {
            keys.add(new StockLedgerService.BalanceKey(line.getProductId(), rc.getWarehouseId(), null));
        }
        Map<StockLedgerService.BalanceKey, StockBalance> locked = ledger.lockBalances(keys);
        for (ReturnCaseLine line : postable) {
            BigDecimal qty = line.getApprovedRestockQuantity().subtract(line.getPostedRestockQuantity());
            Product product = products.findById(line.getProductId()).orElseThrow(() -> new NotFoundException("Product not found"));
            BigDecimal baseQty = uomService.toBaseQuantity(product.getId(), line.getUnitOfMeasureId(), qty);
            StockMovement movement = ledger.post(StockLedgerService.Posting.of(
                    StockMovement.Type.RETURN, line.getProductId(), rc.getWarehouseId(), baseQty,
                    product.getBaseUomId(), rc.getReturnNumber(), "Customer return restock " + rc.getReturnNumber())
                    .withSourceUnit(line.getUnitOfMeasureId(), qty)
                    .withDisposition("SELLABLE"), locked);
            line.markPosted(movement.getId(), qty);
        }
        rc.markPosted(actorId());
        audit.record("RETURN_CASE", rc.getId(), rc.getReturnNumber(), "POSTED_TO_INVENTORY", "Approved restock quantities posted to inventory");
        return toResponse(rc);
    }

    @PreAuthorize("@permissions.has('distribution:return')")
    public ReturnDtos.ReturnResponse close(Long id, ReturnDtos.DecisionRequest request) {
        ReturnCase rc = requireReturn(id);
        requireOperateWarehouse(rc.getWarehouseId());
        if (rc.getStatus() == ReturnCase.Status.CLOSED) throw new ConflictException("Return case is already closed");
        // ensure no unposted approved restock
        boolean hasUnposted = rc.getLines().stream().anyMatch(l -> l.getApprovedRestockQuantity().subtract(l.getPostedRestockQuantity()).compareTo(BigDecimal.ZERO) > 0);
        if (hasUnposted) throw new ConflictException("Post approved restock quantities before closing the return case");
        String reason = request == null ? null : trim(request.reason());
        if (reason == null) throw new IllegalArgumentException("Close reason is required");
        rc.close(actorId(), reason);
        audit.record("RETURN_CASE", rc.getId(), rc.getReturnNumber(), "CLOSED", reason);
        return toResponse(rc);
    }

    private ReturnCase requireReturn(Long id) { return returns.findById(id).orElseThrow(() -> new NotFoundException("Return case not found")); }
    private void requireWarehouseRead(Long warehouseId) { if (!permissions.canAccessWarehouse(warehouseId)) throw new ForbiddenException("Warehouse is outside your assigned scope"); }
    private void requireOperateWarehouse(Long warehouseId) { if (!permissions.canOperateWarehouse(warehouseId)) throw new ForbiddenException("You do not have operating access to this warehouse"); }
    private String username(Long userId) { return userId == null ? null : users.findById(userId).map(u -> u.getUsername()).orElse(null); }
    private Long actorId() { var auth = SecurityContextHolder.getContext().getAuthentication(); if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails d) return d.userId(); throw new ForbiddenException("Authentication required"); }
    private String trim(String v) { return v == null || v.isBlank() ? null : v.trim(); }

    public ReturnDtos.ReturnResponse toResponse(ReturnCase rc) {
        SalesOrder order = salesOrders.findById(rc.getSalesOrderId()).orElse(null);
        Consignment consignment = rc.getConsignmentId() == null ? null : consignments.findById(rc.getConsignmentId()).orElse(null);
        Customer customer = customers.findById(rc.getCustomerId()).orElse(null);
        Warehouse warehouse = warehouses.findById(rc.getWarehouseId()).orElse(null);
        Map<Long, Product> productMap = products.findAllById(rc.getLines().stream().map(ReturnCaseLine::getProductId).toList()).stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, String> uomCodes = units.findAllById(rc.getLines().stream().map(ReturnCaseLine::getUnitOfMeasureId).toList()).stream().collect(Collectors.toMap(u -> u.getId(), u -> u.getCode()));
        List<ReturnDtos.LineResponse> lines = rc.getLines().stream().map(l -> {
            Product p = productMap.get(l.getProductId());
            return new ReturnDtos.LineResponse(l.getId(), l.getSalesOrderLineId(), l.getConsignmentLineId(), l.getProductId(),
                    p == null ? null : p.getSku(), p == null ? null : p.getName(), l.getUnitOfMeasureId(), uomCodes.get(l.getUnitOfMeasureId()),
                    l.getRequestedQuantity(), l.getReceivedQuantity(), l.getInspectedQuantity(), l.getApprovedRestockQuantity(), l.getPostedRestockQuantity(),
                    l.getDisposition(), l.getConditionNotes(), l.getInventoryMovementId());
        }).toList();
        return new ReturnDtos.ReturnResponse(rc.getId(), rc.getReturnNumber(), rc.getSalesOrderId(), order == null ? null : order.getOrderNumber(),
                rc.getConsignmentId(), consignment == null ? null : consignment.getConsignmentNumber(),
                rc.getCustomerId(), customer == null ? null : customer.getName(),
                rc.getWarehouseId(), warehouse == null ? null : warehouse.getCode(), rc.getStatus(), rc.getReason(), rc.getNotes(),
                rc.getCreatedBy(), username(rc.getCreatedBy()), rc.getReceivedBy(), username(rc.getReceivedBy()), rc.getReceivedAt(),
                rc.getInspectedBy(), username(rc.getInspectedBy()), rc.getInspectedAt(), rc.getPostedBy(), username(rc.getPostedBy()), rc.getPostedAt(),
                rc.getClosedBy(), username(rc.getClosedBy()), rc.getClosedAt(), rc.getCloseReason(),
                rc.getCreatedAt(), rc.getUpdatedAt(), lines);
    }
}
