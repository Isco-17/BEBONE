package com.bebone.sales.customer;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.security.BeboneUserDetails;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Map;

@Service
@Transactional
public class CustomerService {
    private final CustomerRepository customers;
    private final AuditService auditService;

    public CustomerService(CustomerRepository customers, AuditService auditService) {
        this.customers = customers;
        this.auditService = auditService;
    }

    @PreAuthorize("@permissions.has('sales:customer_manage')")
    public CustomerDtos.CustomerResponse create(CustomerDtos.CreateCustomerRequest request) {
        String code = request.customerCode().trim().toUpperCase();
        if (customers.existsByCustomerCodeIgnoreCase(code)) throw new ConflictException("Customer code already exists");
        String taxId = trim(request.taxIdentifier());
        if (taxId != null && customers.existsByTaxIdentifierIgnoreCase(taxId)) {
            throw new ConflictException("Customer tax identifier already exists");
        }
        Customer saved = customers.save(new Customer(code, request.name().trim(), request.customerType(),
                trim(request.contactPerson()), trim(request.phone()), trim(request.email()), trim(request.address()),
                taxId, request.creditLimit(), trim(request.notes()), actorId()));
        auditService.record("CUSTOMER_CREATED", "CUSTOMER", String.valueOf(saved.getId()),
                "Customer created", Map.of("customerCode", code, "name", saved.getName()));
        return CustomerDtos.CustomerResponse.from(saved);
    }

    @PreAuthorize("@permissions.has('sales:read')")
    @Transactional(readOnly = true)
    public PageResponse<CustomerDtos.CustomerResponse> list(String q, Customer.Status status, Pageable pageable) {
        Specification<Customer> spec = (root, query, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("customerCode")), pattern),
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("contactPerson"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("phone"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("email"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("taxIdentifier"), "")), pattern)));
            }
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<Customer> page = customers.findAll(spec, pageable);
        return PageResponse.of(page.map(CustomerDtos.CustomerResponse::from));
    }

    @PreAuthorize("@permissions.has('sales:read')")
    @Transactional(readOnly = true)
    public CustomerDtos.CustomerResponse get(Long id) { return CustomerDtos.CustomerResponse.from(require(id)); }

    @PreAuthorize("@permissions.has('sales:customer_manage')")
    public CustomerDtos.CustomerResponse update(Long id, CustomerDtos.UpdateCustomerRequest request) {
        Customer customer = require(id);
        String taxId = trim(request.taxIdentifier());
        if (taxId != null && customers.existsByTaxIdentifierIgnoreCaseAndIdNot(taxId, id)) {
            throw new ConflictException("Customer tax identifier already exists");
        }
        customer.update(request.name().trim(), request.customerType(), trim(request.contactPerson()),
                trim(request.phone()), trim(request.email()), trim(request.address()), taxId,
                request.creditLimit(), trim(request.notes()));
        auditService.record("CUSTOMER_UPDATED", "CUSTOMER", String.valueOf(id),
                "Customer updated", Map.of("customerCode", customer.getCustomerCode()));
        return CustomerDtos.CustomerResponse.from(customer);
    }

    @PreAuthorize("@permissions.has('sales:customer_manage')")
    public CustomerDtos.CustomerResponse setStatus(Long id, Customer.Status status) {
        Customer customer = require(id);
        customer.setStatus(status);
        auditService.record(status == Customer.Status.ACTIVE ? "CUSTOMER_ACTIVATED" : "CUSTOMER_DEACTIVATED",
                "CUSTOMER", String.valueOf(id), "Customer status changed",
                Map.of("customerCode", customer.getCustomerCode(), "status", status.name()));
        return CustomerDtos.CustomerResponse.from(customer);
    }

    public Customer requireActive(Long id) {
        Customer customer = require(id);
        if (customer.getStatus() != Customer.Status.ACTIVE) {
            throw new ConflictException("Customer is inactive and cannot be used for new sales orders");
        }
        return customer;
    }

    public Customer require(Long id) {
        return customers.findById(id).orElseThrow(() -> new NotFoundException("Customer not found"));
    }

    private Long actorId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.userId();
        return null;
    }

    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
