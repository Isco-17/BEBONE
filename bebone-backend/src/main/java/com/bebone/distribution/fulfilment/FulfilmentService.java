package com.bebone.distribution.fulfilment;

import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.ProductService;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.distribution.common.DistributionAuditService;
import com.bebone.distribution.common.DistributionReference;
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
public class FulfilmentService {
    private final FulfilmentTaskRepository tasks;
    private final FulfilmentTaskLineRepository taskLines;
    private final SalesOrderRepository salesOrders;
    private final SalesOrderLineRepository salesOrderLines;
    private final ProductRepository products;
    private final ProductService productService;
    private final UnitOfMeasureRepository units;
    private final WarehouseRepository warehouses;
    private final UserRepository users;
    private final PermissionGuard permissions;
    private final DistributionAuditService audit;

    public FulfilmentService(FulfilmentTaskRepository tasks, FulfilmentTaskLineRepository taskLines,
                             SalesOrderRepository salesOrders, SalesOrderLineRepository salesOrderLines,
                             ProductRepository products, ProductService productService,
                             UnitOfMeasureRepository units, WarehouseRepository warehouses,
                             UserRepository users, PermissionGuard permissions, DistributionAuditService audit) {
        this.tasks = tasks; this.taskLines = taskLines; this.salesOrders = salesOrders;
        this.salesOrderLines = salesOrderLines; this.products = products; this.productService = productService;
        this.units = units; this.warehouses = warehouses; this.users = users; this.permissions = permissions;
        this.audit = audit;
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public FulfilmentDtos.TaskResponse create(FulfilmentDtos.CreateTaskRequest request) {
        SalesOrder order = salesOrders.findById(request.salesOrderId())
                .orElseThrow(() -> new NotFoundException("Sales order not found"));
        if (order.getStatus() != SalesOrder.Status.APPROVED && order.getStatus() != SalesOrder.Status.PARTIALLY_FULFILLED) {
            throw new ConflictException("Only approved sales orders can be released for fulfilment");
        }
        Warehouse warehouse = requireWarehouse(request.warehouseId());
        if (!Objects.equals(order.getWarehouseId(), warehouse.getId())) {
            throw new ConflictException("Fulfilment warehouse must match the sales order warehouse");
        }
        requireOperateWarehouse(warehouse.getId());
        if (request.assignedToUserId() != null) {
            users.findById(request.assignedToUserId()).orElseThrow(() -> new NotFoundException("Assigned user not found"));
        }
        FulfilmentTask task = new FulfilmentTask(DistributionReference.generate("FT"), order.getId(),
                warehouse.getId(), request.assignedToUserId(), trim(request.notes()), actorId());
        Map<Long, SalesOrderLine> orderLinesById = order.getLines().stream()
                .collect(Collectors.toMap(SalesOrderLine::getId, l -> l));
        Set<Long> seen = new HashSet<>();
        for (FulfilmentDtos.LineRequest lineReq : request.lines()) {
            if (!seen.add(lineReq.salesOrderLineId())) {
                throw new IllegalArgumentException("Duplicate sales order line in fulfilment task");
            }
            SalesOrderLine source = orderLinesById.get(lineReq.salesOrderLineId());
            if (source == null) {
                throw new ConflictException("Sales order line does not belong to the selected order");
            }
            Product product = products.findById(source.getProductId())
                    .orElseThrow(() -> new NotFoundException("Product not found"));
            productService.assertActiveForNewTransaction(product.getId());
            BigDecimal requested = lineReq.requestedQuantity();
            if (requested.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("Requested quantity must be greater than zero");
            BigDecimal alreadyAllocated = tasks.sumAllocatedForOrderLine(order.getId(), source.getId());
            BigDecimal remaining = source.getOrderedQuantity().subtract(source.getFulfilledQuantity()).subtract(alreadyAllocated);
            if (requested.compareTo(remaining) > 0) {
                throw new ConflictException("Requested quantity exceeds remaining order quantity for line " + source.getId());
            }
            task.addLine(new FulfilmentTaskLine(source.getId(), source.getProductId(), source.getUnitOfMeasureId(), requested));
        }
        FulfilmentTask saved = tasks.saveAndFlush(task);
        audit.record("FULFILMENT_TASK", saved.getId(), saved.getTaskNumber(), "CREATED", "Fulfilment task created for order " + order.getOrderNumber());
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('distribution:read')")
    @Transactional(readOnly = true)
    public PageResponse<FulfilmentDtos.TaskResponse> list(FulfilmentTask.Status status, Long warehouseId,
                                                          Long salesOrderId, Pageable pageable) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Specification<FulfilmentTask> spec = (root, q, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (warehouseId != null) predicates.add(cb.equal(root.get("warehouseId"), warehouseId));
            if (salesOrderId != null) predicates.add(cb.equal(root.get("salesOrderId"), salesOrderId));
            if (!accessible.isEmpty()) predicates.add(root.get("warehouseId").in(accessible));
            else predicates.add(cb.disjunction());
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<FulfilmentTask> page = tasks.findAll(spec, pageable);
        return PageResponse.of(page.map(this::toResponse));
    }

    @PreAuthorize("@permissions.has('distribution:read')")
    @Transactional(readOnly = true)
    public FulfilmentDtos.TaskResponse get(Long id) {
        FulfilmentTask task = requireTask(id);
        requireWarehouseRead(task.getWarehouseId());
        return toResponse(task);
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public FulfilmentDtos.TaskResponse assign(Long id, FulfilmentDtos.AssignRequest request) {
        FulfilmentTask task = requireTask(id);
        requireOperateWarehouse(task.getWarehouseId());
        assertNotFinal(task);
        users.findById(request.assignedToUserId()).orElseThrow(() -> new NotFoundException("Assigned user not found"));
        task.assignTo(request.assignedToUserId());
        audit.record("FULFILMENT_TASK", task.getId(), task.getTaskNumber(), "ASSIGNED", "Assigned to user " + request.assignedToUserId());
        return toResponse(task);
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public FulfilmentDtos.TaskResponse release(Long id) {
        FulfilmentTask task = requireTask(id);
        requireOperateWarehouse(task.getWarehouseId());
        if (task.getStatus() != FulfilmentTask.Status.PENDING) {
            throw new ConflictException("Only pending fulfilment tasks can be released");
        }
        task.release(actorId());
        audit.record("FULFILMENT_TASK", task.getId(), task.getTaskNumber(), "RELEASED", "Task released for picking");
        return toResponse(task);
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public FulfilmentDtos.TaskResponse pick(Long id, FulfilmentDtos.PickRequest request) {
        FulfilmentTask task = requireTask(id);
        requireOperateWarehouse(task.getWarehouseId());
        if (!(task.getStatus() == FulfilmentTask.Status.RELEASED || task.getStatus() == FulfilmentTask.Status.PICKING
                || task.getStatus() == FulfilmentTask.Status.PARTIALLY_PICKED)) {
            throw new ConflictException("Task is not in a pickable state");
        }
        task.markPicking();
        Map<Long, FulfilmentTaskLine> lineMap = task.getLines().stream().collect(Collectors.toMap(FulfilmentTaskLine::getId, l -> l));
        boolean anyShort = false;
        for (FulfilmentDtos.PickLineRequest lineReq : request.lines()) {
            FulfilmentTaskLine line = lineMap.get(lineReq.fulfilmentTaskLineId());
            if (line == null) throw new NotFoundException("Fulfilment task line not found: " + lineReq.fulfilmentTaskLineId());
            BigDecimal picked = lineReq.pickedQuantity() == null ? BigDecimal.ZERO : lineReq.pickedQuantity();
            BigDecimal shortage = lineReq.shortageQuantity() == null ? BigDecimal.ZERO : lineReq.shortageQuantity();
            if (picked.compareTo(BigDecimal.ZERO) < 0 || shortage.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Picked and shortage quantities must not be negative");
            }
            if (picked.compareTo(BigDecimal.ZERO) == 0 && shortage.compareTo(BigDecimal.ZERO) == 0) {
                throw new IllegalArgumentException("Each pick line must record a picked or shortage quantity");
            }
            BigDecimal remaining = line.remainingToPick();
            if (picked.add(shortage).compareTo(remaining) > 0) {
                throw new ConflictException("Picked + shortage exceeds remaining quantity for line " + line.getId());
            }
            line.pick(picked, shortage, lineReq.notes());
        }
        boolean allResolved = task.getLines().stream().allMatch(l -> l.remainingToPick().compareTo(BigDecimal.ZERO) == 0);
        anyShort = task.getLines().stream().anyMatch(l -> l.getShortageQuantity().compareTo(BigDecimal.ZERO) > 0 || l.getPickedQuantity().compareTo(l.getRequestedQuantity()) < 0);
        if (allResolved) task.markPicked(anyShort); else task.markPicking();
        audit.record("FULFILMENT_TASK", task.getId(), task.getTaskNumber(), "PICKED", "Picking recorded");
        return toResponse(task);
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public FulfilmentDtos.TaskResponse pack(Long id, FulfilmentDtos.PackRequest request) {
        FulfilmentTask task = requireTask(id);
        requireOperateWarehouse(task.getWarehouseId());
        if (!(task.getStatus() == FulfilmentTask.Status.PICKED || task.getStatus() == FulfilmentTask.Status.PARTIALLY_PICKED
                || task.getStatus() == FulfilmentTask.Status.PACKED || task.getStatus() == FulfilmentTask.Status.PARTIALLY_PACKED
                || task.getStatus() == FulfilmentTask.Status.PICKING)) {
            throw new ConflictException("Task is not in a packable state");
        }
        Map<Long, FulfilmentTaskLine> lineMap = task.getLines().stream().collect(Collectors.toMap(FulfilmentTaskLine::getId, l -> l));
        for (FulfilmentDtos.PackLineRequest lineReq : request.lines()) {
            FulfilmentTaskLine line = lineMap.get(lineReq.fulfilmentTaskLineId());
            if (line == null) throw new NotFoundException("Fulfilment task line not found: " + lineReq.fulfilmentTaskLineId());
            BigDecimal packed = lineReq.packedQuantity();
            if (packed.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("Packed quantity must be greater than zero");
            if (packed.compareTo(line.remainingToPack()) > 0) {
                throw new ConflictException("Packed quantity exceeds remaining picked quantity for line " + line.getId());
            }
            line.pack(packed);
        }
        boolean allPacked = task.getLines().stream().allMatch(l -> l.remainingToPack().compareTo(BigDecimal.ZERO) == 0 && l.getPickedQuantity().compareTo(BigDecimal.ZERO) > 0);
        boolean anyPacked = task.getLines().stream().anyMatch(l -> l.getPackedQuantity().compareTo(BigDecimal.ZERO) > 0);
        if (allPacked) task.markPacked(task.getLines().stream().anyMatch(l -> l.getPickedQuantity().compareTo(l.getRequestedQuantity()) < 0));
        else if (anyPacked) task.markPacked(true);
        audit.record("FULFILMENT_TASK", task.getId(), task.getTaskNumber(), "PACKED", "Packing recorded");
        return toResponse(task);
    }

    @PreAuthorize("@permissions.has('distribution:manage')")
    public FulfilmentDtos.TaskResponse cancel(Long id, FulfilmentDtos.DecisionRequest request) {
        FulfilmentTask task = requireTask(id);
        requireOperateWarehouse(task.getWarehouseId());
        if (task.getStatus() == FulfilmentTask.Status.CANCELLED || task.getStatus() == FulfilmentTask.Status.COMPLETED) {
            throw new ConflictException("Task cannot be cancelled in its current state");
        }
        boolean hasDispatched = task.getLines().stream().anyMatch(l -> l.getDispatchedQuantity().compareTo(BigDecimal.ZERO) > 0);
        if (hasDispatched) throw new ConflictException("Cannot cancel a task with dispatched quantities");
        String reason = request == null ? null : trim(request.reason());
        if (reason == null) throw new IllegalArgumentException("Cancel reason is required");
        task.cancel(actorId(), reason);
        audit.record("FULFILMENT_TASK", task.getId(), task.getTaskNumber(), "CANCELLED", reason);
        return toResponse(task);
    }

    FulfilmentTask requireTask(Long id) {
        return tasks.findById(id).orElseThrow(() -> new NotFoundException("Fulfilment task not found"));
    }

    void requireOperateWarehouse(Long warehouseId) {
        if (!permissions.canOperateWarehouse(warehouseId)) {
            throw new ForbiddenException("You do not have operating access to this warehouse");
        }
    }

    void requireWarehouseRead(Long warehouseId) {
        if (!permissions.canAccessWarehouse(warehouseId)) {
            throw new ForbiddenException("Warehouse is outside your assigned scope");
        }
    }

    private Warehouse requireWarehouse(Long warehouseId) {
        Warehouse warehouse = warehouses.findById(warehouseId).orElseThrow(() -> new NotFoundException("Warehouse not found"));
        if (!warehouse.isActive()) throw new ConflictException("Inactive warehouse cannot be used for fulfilment");
        if (!permissions.canAccessWarehouse(warehouseId)) throw new ForbiddenException("Warehouse is outside your assigned scope");
        return warehouse;
    }

    private void assertNotFinal(FulfilmentTask task) {
        if (task.getStatus() == FulfilmentTask.Status.CANCELLED || task.getStatus() == FulfilmentTask.Status.COMPLETED) {
            throw new ConflictException("Fulfilment task is already closed");
        }
    }


    public FulfilmentDtos.TaskResponse toResponse(FulfilmentTask task) {
        SalesOrder order = salesOrders.findById(task.getSalesOrderId()).orElse(null);
        Warehouse warehouse = warehouses.findById(task.getWarehouseId()).orElse(null);
        Map<Long, Product> productMap = products.findAllById(task.getLines().stream().map(FulfilmentTaskLine::getProductId).toList())
                .stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, String> uomCodes = units.findAllById(task.getLines().stream().map(FulfilmentTaskLine::getUnitOfMeasureId).toList())
                .stream().collect(Collectors.toMap(u -> u.getId(), u -> u.getCode()));
        List<FulfilmentDtos.LineResponse> lines = task.getLines().stream().map(l -> {
            Product p = productMap.get(l.getProductId());
            return new FulfilmentDtos.LineResponse(l.getId(), l.getSalesOrderLineId(), l.getProductId(),
                    p == null ? null : p.getSku(), p == null ? null : p.getName(),
                    l.getUnitOfMeasureId(), uomCodes.get(l.getUnitOfMeasureId()),
                    l.getRequestedQuantity(), l.getPickedQuantity(), l.getPackedQuantity(),
                    l.getDispatchedQuantity(), l.getShortageQuantity(),
                    l.remainingToPick(), l.remainingToPack(), l.remainingToDispatch(), l.getNotes());
        }).toList();
        return new FulfilmentDtos.TaskResponse(task.getId(), task.getTaskNumber(), task.getSalesOrderId(),
                order == null ? null : order.getOrderNumber(), task.getWarehouseId(),
                warehouse == null ? null : warehouse.getCode(), task.getStatus(),
                task.getAssignedTo(), username(task.getAssignedTo()), task.getNotes(),
                task.getCreatedBy(), username(task.getCreatedBy()),
                task.getReleasedBy(), username(task.getReleasedBy()), task.getReleasedAt(),
                task.getCompletedAt(), task.getCancelledBy(), username(task.getCancelledBy()),
                task.getCancelledAt(), task.getCancelReason(),
                task.getCreatedAt(), task.getUpdatedAt(), lines);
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
