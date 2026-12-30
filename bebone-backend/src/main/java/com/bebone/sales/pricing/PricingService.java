package com.bebone.sales.pricing;

import com.bebone.audit.AuditService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.common.ConflictException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.sales.common.SalesProperties;
import com.bebone.security.BeboneUserDetails;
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
public class PricingService {
    private final PriceListRepository priceLists;
    private final ProductPriceRepository prices;
    private final ProductRepository products;
    private final AuditService auditService;
    private final SalesProperties properties;

    public PricingService(PriceListRepository priceLists, ProductPriceRepository prices,
                          ProductRepository products, AuditService auditService, SalesProperties properties) {
        this.priceLists = priceLists;
        this.prices = prices;
        this.products = products;
        this.auditService = auditService;
        this.properties = properties;
    }

    @PreAuthorize("@permissions.has('sales:price_manage')")
    public PricingDtos.PriceListResponse createPriceList(PricingDtos.CreatePriceListRequest request) {
        String code = request.code().trim().toUpperCase();
        if (priceLists.existsByCodeIgnoreCase(code)) throw new ConflictException("Price list code already exists");
        validateDates(request.validFrom(), request.validTo());
        PriceList saved = priceLists.save(new PriceList(code, request.name().trim(),
                normalizeCurrency(request.currencyCode()), request.validFrom(), request.validTo(),
                trim(request.notes()), actorId()));
        auditService.record("PRICE_LIST_CREATED", "PRICE_LIST", String.valueOf(saved.getId()),
                "Price list created", Map.of("code", code));
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('sales:read')")
    @Transactional(readOnly = true)
    public PageResponse<PricingDtos.PriceListResponse> listPriceLists(String q, PriceList.Status status, Pageable pageable) {
        Specification<PriceList> spec = (root, query, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.toLowerCase() + "%";
                predicates.add(cb.or(cb.like(cb.lower(root.get("code")), pattern),
                        cb.like(cb.lower(root.get("name")), pattern)));
            }
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<PriceList> page = priceLists.findAll(spec, pageable);
        return PageResponse.of(page.map(this::toResponse));
    }

    @PreAuthorize("@permissions.has('sales:read')")
    @Transactional(readOnly = true)
    public PricingDtos.PriceListResponse getPriceList(Long id) { return toResponse(requirePriceList(id)); }

    @PreAuthorize("@permissions.has('sales:price_manage')")
    public PricingDtos.PriceListResponse updatePriceList(Long id, PricingDtos.UpdatePriceListRequest request) {
        PriceList pl = requirePriceList(id);
        validateDates(request.validFrom(), request.validTo());
        pl.update(request.name().trim(), normalizeCurrency(request.currencyCode()),
                request.validFrom(), request.validTo(), trim(request.notes()));
        auditService.record("PRICE_LIST_UPDATED", "PRICE_LIST", String.valueOf(id),
                "Price list updated", Map.of("code", pl.getCode()));
        return toResponse(pl);
    }

    @PreAuthorize("@permissions.has('sales:price_manage')")
    public PricingDtos.PriceListResponse setStatus(Long id, PriceList.Status status) {
        PriceList pl = requirePriceList(id);
        pl.setStatus(status);
        auditService.record(status == PriceList.Status.ACTIVE ? "PRICE_LIST_ACTIVATED" : "PRICE_LIST_DEACTIVATED",
                "PRICE_LIST", String.valueOf(id), "Price list status changed",
                Map.of("code", pl.getCode(), "status", status.name()));
        return toResponse(pl);
    }

    @PreAuthorize("@permissions.has('sales:price_manage')")
    public PricingDtos.ProductPriceResponse addOrUpdatePrice(Long priceListId, PricingDtos.PriceItemRequest request) {
        PriceList pl = requirePriceList(priceListId);
        Product product = products.findById(request.productId())
                .orElseThrow(() -> new NotFoundException("Product not found"));
        if (!product.isActive()) throw new ConflictException("Inactive product cannot be priced");
        validateDates(request.validFrom(), request.validTo());
        if (request.unitPrice() == null || request.unitPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Unit price must not be negative");
        }
        ProductPrice.Status status = request.status() == null ? ProductPrice.Status.ACTIVE : request.status();
        if (status == ProductPrice.Status.ACTIVE
                && prices.existsOverlapping(priceListId, product.getId(), request.validFrom(), request.validTo(), null)) {
            throw new ConflictException("Overlapping active price exists for this product and price list");
        }
        ProductPrice saved = prices.saveAndFlush(new ProductPrice(priceListId, product.getId(),
                request.unitPrice(), request.validFrom(), request.validTo()));
        if (status == ProductPrice.Status.INACTIVE) saved.update(saved.getUnitPrice(), saved.getValidFrom(), saved.getValidTo(), ProductPrice.Status.INACTIVE);
        auditService.record("PRODUCT_PRICE_SET", "PRODUCT_PRICE", String.valueOf(saved.getId()),
                "Product price set", Map.of("priceListCode", pl.getCode(), "productSku", product.getSku(),
                        "unitPrice", saved.getUnitPrice().toPlainString()));
        return toPriceResponse(saved, pl, product);
    }

    @PreAuthorize("@permissions.has('sales:price_manage')")
    public PricingDtos.ProductPriceResponse updatePrice(Long priceListId, Long priceId, PricingDtos.PriceItemRequest request) {
        PriceList pl = requirePriceList(priceListId);
        ProductPrice price = prices.findById(priceId).orElseThrow(() -> new NotFoundException("Product price not found"));
        if (!price.getPriceListId().equals(priceListId)) throw new NotFoundException("Product price not found");
        Product product = products.findById(request.productId()).orElseThrow(() -> new NotFoundException("Product not found"));
        if (!product.getId().equals(price.getProductId())) {
            throw new IllegalArgumentException("Product cannot be changed for an existing price row");
        }
        validateDates(request.validFrom(), request.validTo());
        ProductPrice.Status status = request.status() == null ? price.getStatus() : request.status();
        if (status == ProductPrice.Status.ACTIVE
                && prices.existsOverlapping(priceListId, product.getId(), request.validFrom(), request.validTo(), priceId)) {
            throw new ConflictException("Overlapping active price exists for this product and price list");
        }
        price.update(request.unitPrice(), request.validFrom(), request.validTo(), status);
        auditService.record("PRODUCT_PRICE_UPDATED", "PRODUCT_PRICE", String.valueOf(priceId),
                "Product price updated", Map.of("priceListCode", pl.getCode(), "productSku", product.getSku()));
        return toPriceResponse(price, pl, product);
    }

    @PreAuthorize("@permissions.has('sales:read')")
    @Transactional(readOnly = true)
    public PricingDtos.QuoteResponse quote(Long priceListId, Long productId, LocalDate asOf) {
        PriceList pl = requireActivePriceList(priceListId);
        Product product = products.findById(productId).orElseThrow(() -> new NotFoundException("Product not found"));
        if (!product.isActive()) throw new ConflictException("Product is inactive");
        LocalDate date = asOf == null ? LocalDate.now(java.time.ZoneOffset.UTC) : asOf;
        if (pl.getValidFrom() != null && date.isBefore(pl.getValidFrom())) {
            throw new ConflictException("Price list is not effective for the requested date");
        }
        if (pl.getValidTo() != null && date.isAfter(pl.getValidTo())) {
            throw new ConflictException("Price list is not effective for the requested date");
        }
        ProductPrice price = prices.findApplicable(priceListId, productId, date).stream().findFirst()
                .orElseThrow(() -> new ConflictException("No active price found for product in selected price list"));
        return new PricingDtos.QuoteResponse(pl.getId(), pl.getCode(), product.getId(), product.getSku(),
                price.getUnitPrice(), pl.getCurrencyCode(), date);
    }

    public ProductPrice requireApplicablePrice(Long priceListId, Long productId, LocalDate asOf) {
        PriceList pl = requireActivePriceList(priceListId);
        LocalDate date = asOf == null ? LocalDate.now(java.time.ZoneOffset.UTC) : asOf;
        if (pl.getValidFrom() != null && date.isBefore(pl.getValidFrom())) {
            throw new ConflictException("Price list is not effective for the order date");
        }
        if (pl.getValidTo() != null && date.isAfter(pl.getValidTo())) {
            throw new ConflictException("Price list is not effective for the order date");
        }
        return prices.findApplicable(priceListId, productId, date).stream().findFirst()
                .orElseThrow(() -> new ConflictException("No active price found for product " + productId + " in selected price list"));
    }

    public PriceList requireActivePriceList(Long id) {
        PriceList pl = requirePriceList(id);
        if (pl.getStatus() != PriceList.Status.ACTIVE) throw new ConflictException("Price list is inactive");
        return pl;
    }

    public PriceList requirePriceList(Long id) {
        return priceLists.findById(id).orElseThrow(() -> new NotFoundException("Price list not found"));
    }

    private PricingDtos.PriceListResponse toResponse(PriceList pl) {
        List<PricingDtos.ProductPriceResponse> items = prices.findByPriceListIdOrderByProductIdAsc(pl.getId()).stream()
                .map(p -> toPriceResponse(p, pl, products.findById(p.getProductId()).orElse(null))).toList();
        return new PricingDtos.PriceListResponse(pl.getId(), pl.getCode(), pl.getName(), pl.getCurrencyCode(),
                pl.getValidFrom(), pl.getValidTo(), pl.getStatus(), pl.getNotes(), pl.getCreatedAt(), pl.getUpdatedAt(), items);
    }

    private PricingDtos.ProductPriceResponse toPriceResponse(ProductPrice p, PriceList pl, Product product) {
        return new PricingDtos.ProductPriceResponse(p.getId(), pl.getId(), p.getProductId(),
                product == null ? null : product.getSku(), product == null ? null : product.getName(),
                p.getUnitPrice(), p.getValidFrom(), p.getValidTo(), p.getStatus(), p.getCreatedAt(), p.getUpdatedAt());
    }

    private void validateDates(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new IllegalArgumentException("validTo must not be before validFrom");
        }
    }

    private String normalizeCurrency(String currency) {
        String c = currency == null ? "" : currency.trim().toUpperCase();
        if (c.isBlank()) throw new IllegalArgumentException("Currency code is required");
        if (properties.getOperatingCurrency() != null && !properties.getOperatingCurrency().isBlank()
                && !c.equals(properties.getOperatingCurrency().trim().toUpperCase())) {
            throw new IllegalArgumentException("Only operating currency " + properties.getOperatingCurrency() + " is supported");
        }
        return c;
    }

    private Long actorId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.userId();
        return null;
    }
    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
