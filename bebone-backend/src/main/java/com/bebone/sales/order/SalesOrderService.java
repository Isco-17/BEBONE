package com.bebone.sales.order;

import com.bebone.audit.AuditService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.ProductService;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.inventory.StockBalance;
import com.bebone.inventory.StockBalanceRepository;
import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseRepository;
import com.bebone.sales.common.SalesProperties;
import com.bebone.sales.common.SalesReference;
import com.bebone.sales.customer.Customer;
import com.bebone.sales.customer.CustomerService;
import com.bebone.sales.pricing.PricingService;
import com.bebone.sales.pricing.ProductPrice;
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
import java.time.LocalDate;
import java.util.*;

@Service
@Transactional
public class SalesOrderService {
    private final SalesOrderRepository orders;
    private final SalesOrderApprovalEventRepository approvalEvents;
    private final CustomerService customerService;
    private final PricingService pricingService;
    private final ProductRepository products;
    private final ProductService productService;
    private final UnitOfMeasureRepository units;
    private final WarehouseRepository warehouses;
    private final StockBalanceRepository balances;
    private final PermissionGuard permissions;
    private final UserRepository users;
    private final AuditService auditService;
    private final SalesProperties properties;

    public SalesOrderService(SalesOrderRepository orders, SalesOrderApprovalEventRepository approvalEvents,
                             CustomerService customerService, PricingService pricingService,
                             ProductRepository products, ProductService productService,
                             UnitOfMeasureRepository units, WarehouseRepository warehouses,
                             StockBalanceRepository balances, PermissionGuard permissions,
                             UserRepository users, AuditService auditService, SalesProperties properties) {
        this.orders = orders; this.approvalEvents = approvalEvents; this.customerService = customerService;
        this.pricingService = pricingService; this.products = products; this.productService = productService;
        this.units = units; this.warehouses = warehouses; this.balances = balances; this.permissions = permissions;
        this.users = users; this.auditService = auditService; this.properties = properties;
    }

    @PreAuthorize("@permissions.has('sales:order')")
    public SalesOrderDtos.SalesOrderResponse create(SalesOrderDtos.CreateSalesOrderRequest request) {
        Customer customer = customerService.requireActive(request.customerId());
        Warehouse warehouse = requireWarehouse(request.warehouseId());
        String currency = resolveCurrency(request.currencyCode(), request.priceListId());
        LocalDate orderDate = request.orderDate() == null ? LocalDate.now(java.time.ZoneOffset.UTC) : request.orderDate();
        SalesOrder order = new SalesOrder(SalesReference.generate("SO"), customer.getId(), warehouse.getId(),
                request.priceListId(), orderDate, currency, trim(request.notes()), trim(request.sourceReference()), actorId());
        order.setTaxRatePercent(properties.getTaxRatePercent());
        applyLines(order, request.lines(), orderDate, request.priceListId(), currency);
        SalesOrder saved = orders.saveAndFlush(order);
        audit("SALES_ORDER_CREATED", saved, "Sales order created", Map.of("status", saved.getStatus().name()));
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('sales:read')")
    @Transactional(readOnly = true)
    public PageResponse<SalesOrderDtos.SalesOrderResponse> list(SalesOrder.Status status, Long customerId,
                                                                Long warehouseId, Pageable pageable) {
        Specification<SalesOrder> spec = (root, q, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (customerId != null) predicates.add(cb.equal(root.get("customerId"), customerId));
            if (warehouseId != null) predicates.add(cb.equal(root.get("warehouseId"), warehouseId));
            List<Long> accessible = permissions.accessibleWarehouseIds();
            if (!accessible.isEmpty()) predicates.add(root.get("warehouseId").in(accessible));
            else predicates.add(cb.disjunction());
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<SalesOrder> page = orders.findAll(spec, pageable);
        return PageResponse.of(page.map(this::toResponse));
    }

    @PreAuthorize("@permissions.has('sales:read')")
    @Transactional(readOnly = true)
    public SalesOrderDtos.SalesOrderResponse get(Long id) {
        SalesOrder order = require(id);
        requireWarehouseRead(order.getWarehouseId());
        return toResponse(order);
    }

    @PreAuthorize("@permissions.has('sales:order')")
    public SalesOrderDtos.SalesOrderResponse update(Long id, SalesOrderDtos.CreateSalesOrderRequest request) {
        SalesOrder order = requireEditable(id);
        Customer customer = customerService.requireActive(request.customerId());
        Warehouse warehouse = requireWarehouse(request.warehouseId());
        String currency = resolveCurrency(request.currencyCode(), request.priceListId());
        LocalDate orderDate = request.orderDate() == null ? order.getOrderDate() : request.orderDate();
        order.update(customer.getId(), warehouse.getId(), request.priceListId(), orderDate,
                currency, trim(request.notes()), trim(request.sourceReference()));
        order.setTaxRatePercent(properties.getTaxRatePercent());
        order.clearLines();
        applyLines(order, request.lines(), orderDate, request.priceListId(), currency);
        audit("SALES_ORDER_UPDATED", order, "Sales order updated", Map.of("status", order.getStatus().name()));
        return toResponse(order);
    }

    @PreAuthorize("@permissions.has('sales:order')")
    public SalesOrderDtos.SalesOrderResponse submit(Long id, SalesOrderDtos.DecisionRequest request) {
        SalesOrder order = requireEditable(id);
        if (order.getLines().isEmpty()) throw new ConflictException("Sales order must have at least one line");
        customerService.requireActive(order.getCustomerId());
        validateStockAvailability(order);
        order.submit();
        recordApproval(order, "SUBMITTED", trim(request == null ? null : request.comment()));
        audit("SALES_ORDER_SUBMITTED", order, "Sales order submitted for approval", Map.of());
        return toResponse(order);
    }

    @PreAuthorize("@permissions.has('sales:approve')")
    public SalesOrderDtos.SalesOrderResponse approve(Long id, SalesOrderDtos.DecisionRequest request) {
        SalesOrder order = require(id);
        requireWarehouseRead(order.getWarehouseId());
        if (order.getStatus() != SalesOrder.Status.SUBMITTED) throw new ConflictException("Only submitted sales orders can be approved");
        ensureNotSelf(order.getCreatedBy());
        customerService.requireActive(order.getCustomerId());
        validateStockAvailability(order);
        order.approve(actorId());
        recordApproval(order, "APPROVED", trim(request == null ? null : request.comment()));
        audit("SALES_ORDER_APPROVED", order, "Sales order approved", Map.of("grandTotal", order.getGrandTotal().toPlainString()));
        return toResponse(order);
    }

    @PreAuthorize("@permissions.has('sales:approve')")
    public SalesOrderDtos.SalesOrderResponse reject(Long id, SalesOrderDtos.DecisionRequest request) {
        SalesOrder order = require(id);
        requireWarehouseRead(order.getWarehouseId());
        if (order.getStatus() != SalesOrder.Status.SUBMITTED) throw new ConflictException("Only submitted sales orders can be rejected");
        ensureNotSelf(order.getCreatedBy());
        String reason = requireReason(request);
        order.reject();
        recordApproval(order, "REJECTED", reason);
        audit("SALES_ORDER_REJECTED", order, "Sales order rejected", Map.of("reason", reason));
        return toResponse(order);
    }

    @PreAuthorize("@permissions.has('sales:approve')")
    public SalesOrderDtos.SalesOrderResponse returnForCorrection(Long id, SalesOrderDtos.DecisionRequest request) {
        SalesOrder order = require(id);
        requireWarehouseRead(order.getWarehouseId());
        if (order.getStatus() != SalesOrder.Status.SUBMITTED) throw new ConflictException("Only submitted sales orders can be returned");
        ensureNotSelf(order.getCreatedBy());
        String reason = requireReason(request);
        order.returnForCorrection();
        recordApproval(order, "RETURNED", reason);
        audit("SALES_ORDER_RETURNED", order, "Sales order returned for correction", Map.of("reason", reason));
        return toResponse(order);
    }

    @PreAuthorize("@permissions.has('sales:order')")
    public SalesOrderDtos.SalesOrderResponse cancel(Long id, SalesOrderDtos.DecisionRequest request) {
        SalesOrder order = require(id);
        requireWarehouseRead(order.getWarehouseId());
        if (!(order.getStatus() == SalesOrder.Status.DRAFT || order.getStatus() == SalesOrder.Status.SUBMITTED
                || order.getStatus() == SalesOrder.Status.RETURNED || order.getStatus() == SalesOrder.Status.APPROVED)) {
            throw new ConflictException("Sales order cannot be cancelled in its current state");
        }
        String reason = requireReason(request);
        order.cancel(actorId(), reason);
        recordApproval(order, "CANCELLED", reason);
        audit("SALES_ORDER_CANCELLED", order, "Sales order cancelled", Map.of("reason", reason));
        return toResponse(order);
    }

    @PreAuthorize("@permissions.has('sales:fulfill')")
    public SalesOrderDtos.SalesOrderResponse fulfill(Long id, SalesOrderDtos.DecisionRequest request) {
        SalesOrder order = require(id);
        if (!permissions.canOperateWarehouse(order.getWarehouseId())) {
            throw new ForbiddenException("You do not have operating access to this warehouse");
        }
        if (!(order.getStatus() == SalesOrder.Status.APPROVED || order.getStatus() == SalesOrder.Status.PARTIALLY_FULFILLED)) {
            throw new ConflictException("Only approved sales orders can be fulfilled");
        }
        for (SalesOrderLine line : order.getLines()) {
            if (line.outstandingQuantity().compareTo(BigDecimal.ZERO) > 0) {
                line.fulfill(line.outstandingQuantity());
            }
        }
        order.markFulfilled();
        recordApproval(order, "FULFILLED", trim(request == null ? null : request.comment()));
        audit("SALES_ORDER_FULFILLED", order, "Sales order marked fulfilled", Map.of());
        return toResponse(order);
    }

    @PreAuthorize("@permissions.has('sales:approve')")
    public SalesOrderDtos.SalesOrderResponse close(Long id, SalesOrderDtos.DecisionRequest request) {
        SalesOrder order = require(id);
        requireWarehouseRead(order.getWarehouseId());
        if (!(order.getStatus() == SalesOrder.Status.APPROVED || order.getStatus() == SalesOrder.Status.PARTIALLY_FULFILLED
                || order.getStatus() == SalesOrder.Status.FULFILLED)) {
            throw new ConflictException("Only approved or fulfilled sales orders can be closed");
        }
        String reason = requireReason(request);
        order.close(actorId(), reason);
        recordApproval(order, "CLOSED", reason);
        audit("SALES_ORDER_CLOSED", order, "Sales order closed", Map.of("reason", reason));
        return toResponse(order);
    }

    private void applyLines(SalesOrder order, List<SalesOrderDtos.LineRequest> lineRequests, LocalDate orderDate,
                            Long priceListId, String currency) {
        Set<Long> seenProducts = new HashSet<>();
        for (SalesOrderDtos.LineRequest req : lineRequests) {
            if (!seenProducts.add(req.productId())) {
                throw new IllegalArgumentException("Duplicate product in sales order lines: " + req.productId());
            }
            Product product = products.findById(req.productId()).orElseThrow(() -> new NotFoundException("Product not found"));
            productService.assertActiveForNewTransaction(product.getId());
            if (!Objects.equals(req.unitOfMeasureId(), product.getBaseUomId())) {
                // allow only base UOM for M6 simplicity/consistency with inventory ledger
                throw new IllegalArgumentException("Sales order line UOM must match product base UOM");
            }
            units.findById(req.unitOfMeasureId()).orElseThrow(() -> new NotFoundException("Unit of measure not found"));
            BigDecimal qty = req.orderedQuantity();
            if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("Quantity must be greater than zero");
            BigDecimal discount = req.discountAmount() == null ? BigDecimal.ZERO : req.discountAmount();
            if (discount.compareTo(BigDecimal.ZERO) < 0) throw new IllegalArgumentException("Discount must not be negative");
            BigDecimal unitPrice = resolveUnitPrice(priceListId, product.getId(), orderDate, req.unitPrice(), currency);
            BigDecimal gross = qty.multiply(unitPrice);
            if (discount.compareTo(gross) > 0) throw new IllegalArgumentException("Discount cannot exceed line gross amount");
            SalesOrderLine line = new SalesOrderLine(product.getId(), qty, req.unitOfMeasureId(), unitPrice, discount, trim(req.notes()));
            line.recalculate(order.getTaxRatePercent());
            order.addLine(line);
        }
        order.recalculateTotals();
    }

    private BigDecimal resolveUnitPrice(Long priceListId, Long productId, LocalDate asOf, BigDecimal explicit, String currency) {
        if (priceListId != null) {
            ProductPrice price = pricingService.requireApplicablePrice(priceListId, productId, asOf);
            if (explicit != null && explicit.compareTo(price.getUnitPrice()) != 0) {
                throw new ConflictException("Unit price does not match active price list price for product " + productId);
            }
            // currency checked via price list
            return price.getUnitPrice();
        }
        if (explicit == null || explicit.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Unit price is required when no price list is selected");
        }
        if (currency == null || currency.isBlank()) throw new IllegalArgumentException("Currency code is required");
        return explicit;
    }

    private void validateStockAvailability(SalesOrder order) {
        if (properties.isAllowNegativeStock()) return;
        for (SalesOrderLine line : order.getLines()) {
            BigDecimal available = balances.findByProductIdAndWarehouseId(line.getProductId(), order.getWarehouseId()).stream()
                    .map(StockBalance::getQuantityOnHand)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (available.compareTo(line.getOrderedQuantity()) < 0) {
                throw new ConflictException("Insufficient stock for product " + line.getProductId()
                        + " in warehouse " + order.getWarehouseId() + ": available " + available.toPlainString()
                        + ", requested " + line.getOrderedQuantity().toPlainString());
            }
        }
    }

    private String resolveCurrency(String requestCurrency, Long priceListId) {
        String configured = properties.getOperatingCurrency() == null ? "UGX" : properties.getOperatingCurrency().trim().toUpperCase();
        if (priceListId != null) {
            String listCurrency = pricingService.requireActivePriceList(priceListId).getCurrencyCode();
            if (requestCurrency != null && !requestCurrency.isBlank() && !listCurrency.equalsIgnoreCase(requestCurrency.trim())) {
                throw new IllegalArgumentException("Order currency must match price list currency");
            }
            return listCurrency;
        }
        String currency = requestCurrency == null || requestCurrency.isBlank() ? configured : requestCurrency.trim().toUpperCase();
        if (!currency.equals(configured)) throw new IllegalArgumentException("Only operating currency " + configured + " is supported");
        return currency;
    }

    private Warehouse requireWarehouse(Long warehouseId) {
        Warehouse warehouse = warehouses.findById(warehouseId).orElseThrow(() -> new NotFoundException("Warehouse not found"));
        if (!warehouse.isActive()) throw new ConflictException("Inactive warehouse cannot be used for sales orders");
        if (!permissions.canAccessWarehouse(warehouseId)) throw new ForbiddenException("You do not have access to this warehouse");
        return warehouse;
    }

    private void requireWarehouseRead(Long warehouseId) {
        if (!permissions.canAccessWarehouse(warehouseId)) throw new ForbiddenException("Warehouse is outside your assigned scope");
    }

    private SalesOrder requireEditable(Long id) {
        SalesOrder order = require(id);
        requireWarehouseRead(order.getWarehouseId());
        if (!(order.getStatus() == SalesOrder.Status.DRAFT || order.getStatus() == SalesOrder.Status.RETURNED)) {
            throw new ConflictException("Only draft or returned sales orders can be edited");
        }
        if (!permissions.has("sales:order")) throw new ForbiddenException("You do not have permission for this operation");
        return order;
    }

    public SalesOrder require(Long id) { return orders.findById(id).orElseThrow(() -> new NotFoundException("Sales order not found")); }

    private void ensureNotSelf(Long creatorId) {
        if (Objects.equals(creatorId, actorId())) throw new ForbiddenException("The creator of a sales order cannot approve or decide it");
    }
    private String requireReason(SalesOrderDtos.DecisionRequest request) {
        String reason = trim(request == null ? null : (request.reason() != null ? request.reason() : request.comment()));
        if (reason == null) throw new IllegalArgumentException("A reason/comment is required");
        return reason;
    }

    private void recordApproval(SalesOrder order, String action, String comment) {
        approvalEvents.saveAndFlush(new SalesOrderApprovalEvent(order.getId(), action, actorId(), username(actorId()), comment));
    }

    private void audit(String action, SalesOrder order, String description, Map<String, Object> metadata) {
        Map<String, Object> meta = new LinkedHashMap<>(metadata);
        meta.put("orderNumber", order.getOrderNumber());
        meta.put("customerId", order.getCustomerId());
        meta.put("warehouseId", order.getWarehouseId());
        auditService.record(action, "SALES_ORDER", order.getOrderNumber(), description, meta);
    }

    public SalesOrderDtos.SalesOrderResponse toResponse(SalesOrder order) {
        Customer customer = customerService.require(order.getCustomerId());
        Warehouse warehouse = warehouses.findById(order.getWarehouseId()).orElse(null);
        String priceListCode = order.getPriceListId() == null ? null : pricingService.requirePriceList(order.getPriceListId()).getCode();
        List<SalesOrderDtos.LineResponse> lines = order.getLines().stream().map(line -> {
            Product product = products.findById(line.getProductId()).orElse(null);
            String uomCode = units.findById(line.getUnitOfMeasureId()).map(u -> u.getCode()).orElse(null);
            return new SalesOrderDtos.LineResponse(line.getId(), line.getProductId(),
                    product == null ? null : product.getSku(), product == null ? null : product.getName(),
                    line.getOrderedQuantity(), line.getFulfilledQuantity(), line.outstandingQuantity(),
                    line.getUnitOfMeasureId(), uomCode, line.getUnitPrice(), line.getDiscountAmount(),
                    line.getTaxAmount(), line.getLineTotal(), line.getNotes());
        }).toList();
        List<SalesOrderDtos.ApprovalEventResponse> history = approvalEvents.findBySalesOrderIdOrderByActionAtAsc(order.getId()).stream()
                .map(e -> new SalesOrderDtos.ApprovalEventResponse(e.getId(), e.getAction(), e.getActorUsername(), e.getComment(), e.getActionAt()))
                .toList();
        return new SalesOrderDtos.SalesOrderResponse(order.getId(), order.getOrderNumber(), order.getCustomerId(),
                customer.getCustomerCode(), customer.getName(), order.getWarehouseId(),
                warehouse == null ? null : warehouse.getCode(), order.getPriceListId(), priceListCode,
                order.getStatus(), order.getOrderDate(), order.getCurrencyCode(), order.getSubtotal(),
                order.getDiscountTotal(), order.getTaxRatePercent(), order.getTaxAmount(), order.getGrandTotal(),
                order.getNotes(), order.getSourceReference(), order.getCreatedBy(), username(order.getCreatedBy()),
                order.getApprovedBy(), username(order.getApprovedBy()), order.getApprovedAt(), order.getSubmittedAt(),
                order.getCancelledBy(), username(order.getCancelledBy()), order.getCancelledAt(), order.getCancelReason(),
                order.getFulfilledAt(), order.getClosedBy(), username(order.getClosedBy()), order.getClosedAt(),
                order.getCloseReason(), order.getAmendmentCount(), order.getCreatedAt(), order.getUpdatedAt(),
                lines, history);
    }

    private Long actorId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.userId();
        throw new ForbiddenException("Authentication required");
    }
    private String username(Long userId) {
        if (userId == null) return null;
        return users.findById(userId).map(u -> u.getUsername()).orElse(null);
    }
    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
