package com.bebone.finance;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.reporting.LocalizationProperties;
import com.bebone.reporting.ReportExportService;
import com.bebone.sales.order.SalesOrder;
import com.bebone.sales.order.SalesOrderRepository;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PermissionGuard;
import com.bebone.users.User;
import com.bebone.users.UserRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
public class FinanceService {
    private final InvoiceRepository invoices;
    private final PaymentReferenceRepository payments;
    private final SalesOrderRepository orders;
    private final UserRepository users;
    private final PermissionGuard permissions;
    private final AuditService audit;
    private final FinanceProperties properties;
    private final LocalizationProperties localization;

    public FinanceService(InvoiceRepository invoices, PaymentReferenceRepository payments,
                          SalesOrderRepository orders, UserRepository users,
                          PermissionGuard permissions, AuditService audit,
                          FinanceProperties properties, LocalizationProperties localization) {
        this.invoices = invoices;
        this.payments = payments;
        this.orders = orders;
        this.users = users;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.localization = localization;
    }

    @PreAuthorize("@permissions.has('finance:manage')")
    public FinanceDtos.InvoiceResponse createInvoice(FinanceDtos.CreateInvoiceRequest request) {
        SalesOrder order = orders.findById(request.salesOrderId())
                .orElseThrow(() -> new NotFoundException("Sales order not found"));
        if (!permissions.canAccessWarehouse(order.getWarehouseId())) {
            throw new ForbiddenException("Sales order is outside your warehouse scope");
        }
        if (order.getStatus() != SalesOrder.Status.APPROVED
                && order.getStatus() != SalesOrder.Status.PARTIALLY_FULFILLED
                && order.getStatus() != SalesOrder.Status.FULFILLED
                && order.getStatus() != SalesOrder.Status.CLOSED) {
            throw new IllegalArgumentException("Invoice may only reference an approved or fulfilled sales order");
        }
        if (!order.getCurrencyCode().equalsIgnoreCase(request.currencyCode())) {
            throw new IllegalArgumentException("Invoice currency must match the sales order currency");
        }
        if (request.dueDate() != null && request.dueDate().isBefore(request.invoiceDate())) {
            throw new IllegalArgumentException("Due date must not precede invoice date");
        }
        if (request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Invoice amount must be non-negative");
        }
        if (invoices.findAll().stream().anyMatch(i ->
                i.getInvoiceNumber().equalsIgnoreCase(request.invoiceNumber()))) {
            throw new ConflictException("Invoice number already exists");
        }
        if (request.externalReference() != null && !request.externalReference().isBlank()
                && invoices.findAll().stream().anyMatch(i -> request.externalReference().equalsIgnoreCase(i.getExternalReference()))) {
            throw new ConflictException("External reference already exists");
        }
        Invoice invoice = invoices.save(new Invoice(request.invoiceNumber().trim(), order.getId(),
                request.invoiceDate(), request.dueDate(), request.amount(),
                request.currencyCode().trim().toUpperCase(), request.sourceSystem().trim(),
                request.externalReference() == null || request.externalReference().isBlank()
                        ? null : request.externalReference().trim(),
                request.notes(), currentUser().userId()));
        audit.record("INVOICE_CREATED", "INVOICE", invoice.getId().toString(),
                "Invoice " + invoice.getInvoiceNumber() + " recorded for sales order " + order.getOrderNumber(),
                Map.of("invoiceNumber", invoice.getInvoiceNumber(), "salesOrderId", order.getId(),
                        "amount", invoice.getAmount(), "currencyCode", invoice.getCurrencyCode(),
                        "financeBoundary", "NON_STATUTORY"));
        return toResponse(invoice, order.getOrderNumber());
    }

    @PreAuthorize("@permissions.has('finance:manage')")
    public FinanceDtos.PaymentResponse createPayment(FinanceDtos.CreatePaymentRequest request) {
        Invoice invoice = null;
        String currency = request.currencyCode().trim().toUpperCase();
        if (request.invoiceId() != null) {
            invoice = invoices.findById(request.invoiceId())
                    .orElseThrow(() -> new NotFoundException("Invoice not found"));
            SalesOrder order = orders.findById(invoice.getSalesOrderId())
                    .orElseThrow(() -> new NotFoundException("Sales order not found"));
            if (!permissions.canAccessWarehouse(order.getWarehouseId())) {
                throw new ForbiddenException("Invoice is outside your warehouse scope");
            }
            if (!invoice.getCurrencyCode().equalsIgnoreCase(currency)) {
                throw new IllegalArgumentException("Payment currency must match the invoice currency");
            }
        } else if (!permissions.hasGlobalScope()) {
            throw new ForbiddenException("Unlinked payment references require global scope");
        }
        if (payments.findAll().stream().anyMatch(p ->
                p.getExternalReference().equalsIgnoreCase(request.externalReference()))) {
            throw new ConflictException("Payment external reference already exists");
        }
        PaymentReference payment = payments.save(new PaymentReference(
                invoice == null ? null : invoice.getId(), request.externalReference().trim(),
                request.amount(), currency, request.paymentDate(), request.source().trim(),
                request.notes(), currentUser().userId()));
        audit.record("PAYMENT_REFERENCE_CREATED", "PAYMENT_REFERENCE", payment.getId().toString(),
                "Payment reference " + payment.getExternalReference() + " recorded",
                Map.of("externalReference", payment.getExternalReference(), "amount", payment.getAmount(),
                        "currencyCode", payment.getCurrencyCode(),
                        "invoiceId", payment.getInvoiceId() == null ? "" : payment.getInvoiceId(),
                        "financeBoundary", "NON_STATUTORY"));
        return toResponse(payment, invoice);
    }

    @PreAuthorize("@permissions.has('finance:manage')")
    public FinanceDtos.PaymentResponse reconcilePayment(Long paymentId, FinanceDtos.ReconcilePaymentRequest request) {
        if (!properties.isReconciliationEnabled()) {
            throw new ForbiddenException("Finance reconciliation is disabled by configuration");
        }
        PaymentReference payment = payments.findById(paymentId)
                .orElseThrow(() -> new NotFoundException("Payment reference not found"));
        Invoice invoice = payment.getInvoiceId() == null
                ? null : invoices.findById(payment.getInvoiceId()).orElse(null);
        if (invoice != null) {
            SalesOrder order = orders.findById(invoice.getSalesOrderId())
                    .orElseThrow(() -> new NotFoundException("Sales order not found"));
            if (!permissions.canAccessWarehouse(order.getWarehouseId())) {
                throw new ForbiddenException("Payment is outside your warehouse scope");
            }
        }
        if (payment.getReconciliationStatus() == PaymentReference.ReconciliationStatus.RECONCILED) {
            throw new ConflictException("Payment reference is already reconciled");
        }
        payment.setReconciliationStatus(PaymentReference.ReconciliationStatus.RECONCILED);
        if (invoice != null) invoice.markReconciled();
        audit.record("PAYMENT_RECONCILED", "PAYMENT_REFERENCE", payment.getId().toString(),
                "Payment reference " + payment.getExternalReference() + " reconciled",
                Map.of("externalReference", payment.getExternalReference(),
                        "invoiceId", payment.getInvoiceId() == null ? "" : payment.getInvoiceId(),
                        "notes", request == null || request.notes() == null ? "" : request.notes()));
        return toResponse(payment, invoice);
    }

    @PreAuthorize("@permissions.has('finance:read')")
    @Transactional(readOnly = true)
    public List<FinanceDtos.InvoiceResponse> listInvoices(Long salesOrderId, Invoice.Status status,
                                                          LocalDate from, LocalDate to) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Map<Long, SalesOrder> orderMap = orders.findAll().stream()
                .collect(Collectors.toMap(SalesOrder::getId, o -> o));
        return invoices.findAll().stream()
                .filter(i -> {
                    SalesOrder order = orderMap.get(i.getSalesOrderId());
                    return order != null && accessible.contains(order.getWarehouseId());
                })
                .filter(i -> salesOrderId == null || i.getSalesOrderId().equals(salesOrderId))
                .filter(i -> status == null || i.getStatus() == status)
                .filter(i -> from == null || !i.getInvoiceDate().isBefore(from))
                .filter(i -> to == null || !i.getInvoiceDate().isAfter(to))
                .sorted(Comparator.comparing(Invoice::getInvoiceDate).reversed().thenComparing(Invoice::getId).reversed())
                .map(i -> toResponse(i, orderMap.get(i.getSalesOrderId()).getOrderNumber()))
                .toList();
    }

    @PreAuthorize("@permissions.has('finance:read')")
    @Transactional(readOnly = true)
    public List<FinanceDtos.PaymentResponse> listPayments(Long invoiceId,
                                                          PaymentReference.ReconciliationStatus status,
                                                          LocalDate from, LocalDate to) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Map<Long, Invoice> invoiceMap = invoices.findAll().stream()
                .collect(Collectors.toMap(Invoice::getId, i -> i));
        Map<Long, SalesOrder> orderMap = orders.findAll().stream()
                .collect(Collectors.toMap(SalesOrder::getId, o -> o));
        return payments.findAll().stream()
                .filter(p -> {
                    if (p.getInvoiceId() == null) return permissions.hasGlobalScope();
                    Invoice invoice = invoiceMap.get(p.getInvoiceId());
                    if (invoice == null) return false;
                    SalesOrder order = orderMap.get(invoice.getSalesOrderId());
                    return order != null && accessible.contains(order.getWarehouseId());
                })
                .filter(p -> invoiceId == null || Objects.equals(p.getInvoiceId(), invoiceId))
                .filter(p -> status == null || p.getReconciliationStatus() == status)
                .filter(p -> from == null || !p.getPaymentDate().isBefore(from))
                .filter(p -> to == null || !p.getPaymentDate().isAfter(to))
                .sorted(Comparator.comparing(PaymentReference::getPaymentDate).reversed().thenComparing(PaymentReference::getId).reversed())
                .map(p -> toResponse(p, p.getInvoiceId() == null ? null : invoiceMap.get(p.getInvoiceId())))
                .toList();
    }

    @PreAuthorize("@permissions.has('finance:read')")
    @Transactional(readOnly = true)
    public FinanceDtos.InvoiceResponse getInvoice(Long id) {
        Invoice invoice = invoices.findById(id)
                .orElseThrow(() -> new NotFoundException("Invoice not found"));
        SalesOrder order = orders.findById(invoice.getSalesOrderId())
                .orElseThrow(() -> new NotFoundException("Sales order not found"));
        if (!permissions.canAccessWarehouse(order.getWarehouseId())) {
            throw new ForbiddenException("Invoice is outside your warehouse scope");
        }
        return toResponse(invoice, order.getOrderNumber());
    }

    @PreAuthorize("@permissions.has('finance:read')")
    @Transactional(readOnly = true)
    public FinanceDtos.PaymentResponse getPayment(Long id) {
        PaymentReference payment = payments.findById(id)
                .orElseThrow(() -> new NotFoundException("Payment reference not found"));
        Invoice invoice = payment.getInvoiceId() == null
                ? null : invoices.findById(payment.getInvoiceId()).orElse(null);
        if (invoice == null) {
            if (!permissions.hasGlobalScope()) throw new ForbiddenException("Unlinked payment references require global scope");
        } else {
            SalesOrder order = orders.findById(invoice.getSalesOrderId())
                    .orElseThrow(() -> new NotFoundException("Sales order not found"));
            if (!permissions.canAccessWarehouse(order.getWarehouseId())) {
                throw new ForbiddenException("Payment is outside your warehouse scope");
            }
        }
        return toResponse(payment, invoice);
    }

    @PreAuthorize("@permissions.has('finance:read')")
    @Transactional(readOnly = true)
    public FinanceDtos.FinanceBoundaryResponse boundary() {
        return new FinanceDtos.FinanceBoundaryResponse(false, properties.isReconciliationEnabled(),
                ReportExportService.NON_STATUTORY_LABEL,
                "Finance records are operational references only and are not a statutory accounting ledger; "
                        + "reconciliation requires explicit configuration approval",
                localization.getCurrency(), localization.getTimezone());
    }

    @PreAuthorize("@permissions.has('finance:read')")
    @Transactional(readOnly = true)
    public java.util.Map<String, Object> readiness() {
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("nonStatutory", true);
        out.put("label", ReportExportService.NON_STATUTORY_LABEL);
        out.put("currency", localization.getCurrency());
        out.put("timezone", localization.getTimezone());
        out.put("reconciliationEnabled", properties.isReconciliationEnabled());
        out.put("implementedReports", java.util.List.of(
                "sales-summary","sales-by-product","procurement-summary","inventory-position","inventory-valuation",
                "returns-summary","distribution-summary","management-dashboard","finance-invoices","finance-payment-references"));
        out.put("knownLimitations", java.util.List.of(
                "No general ledger/chart of accounts/journals/statutory financial statements.",
                "No bank feed, payment execution, or gateway integration.",
                "Customer/supplier balances are not published as authoritative without approved complete settlement scope.",
                "Inventory valuation uses weighted-average posted receipt cost only where receipt cost exists; missing costs are disclosed as UNVALUED.",
                "Tax treatment is configuration-driven and must be confirmed by finance owner before external use."));
        out.put("kpiDefinitions", java.util.Map.of(
                "grossSales", "APPROVED/PARTIALLY_FULFILLED/FULFILLED/CLOSED sales orders; excludes draft/submitted/rejected/cancelled.",
                "netSales", "Gross sales value minus return value (discounts already reflected in line totals).",
                "openPurchaseCommitment", "Ordered value minus received value for open POs; cancelled/closed/fully received excluded.",
                "inventoryValuation", "Weighted-average posted receipt unit cost * on-hand quantity; missing cost => UNVALUED."));
        return out;
    }

    private FinanceDtos.InvoiceResponse toResponse(Invoice invoice, String orderNumber) {
        return new FinanceDtos.InvoiceResponse(invoice.getId(), invoice.getInvoiceNumber(),
                invoice.getSalesOrderId(), orderNumber, invoice.getInvoiceDate(), invoice.getDueDate(),
                invoice.getAmount(), invoice.getCurrencyCode(), invoice.getSourceSystem(),
                invoice.getExternalReference(), invoice.getStatus(), invoice.getReconciliationStatus(),
                invoice.getNotes(), username(invoice.getCreatedBy()), invoice.getCreatedAt());
    }

    private FinanceDtos.PaymentResponse toResponse(PaymentReference payment, Invoice invoice) {
        return new FinanceDtos.PaymentResponse(payment.getId(), payment.getInvoiceId(),
                invoice == null ? null : invoice.getInvoiceNumber(), payment.getExternalReference(),
                payment.getAmount(), payment.getCurrencyCode(), payment.getPaymentDate(), payment.getSource(),
                payment.getReconciliationStatus(), payment.getNotes(),
                username(payment.getCreatedBy()), payment.getCreatedAt());
    }

    private String username(Long userId) {
        return users.findById(userId).map(User::getUsername).orElse(null);
    }

    private BeboneUserDetails currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails user) return user;
        throw new ForbiddenException("Authenticated user required");
    }
}
