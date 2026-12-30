package com.bebone.sales.pricing;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface ProductPriceRepository extends JpaRepository<ProductPrice, Long> {
    List<ProductPrice> findByPriceListIdOrderByProductIdAsc(Long priceListId);

    @Query("""
            select p from ProductPrice p
            where p.priceListId = :priceListId and p.productId = :productId and p.status = com.bebone.sales.pricing.ProductPrice$Status.ACTIVE
              and (p.validFrom is null or p.validFrom <= :asOf)
              and (p.validTo is null or p.validTo >= :asOf)
            order by p.validFrom desc nulls last, p.id desc
            """)
    List<ProductPrice> findApplicable(@Param("priceListId") Long priceListId,
                                      @Param("productId") Long productId,
                                      @Param("asOf") LocalDate asOf);

    @Query("""
            select count(p) > 0 from ProductPrice p
            where p.priceListId = :priceListId and p.productId = :productId and p.status = com.bebone.sales.pricing.ProductPrice$Status.ACTIVE
              and (:excludeId is null or p.id <> :excludeId)
              and (p.validFrom is null or p.validFrom <= coalesce(:validTo, p.validFrom))
              and (p.validTo is null or p.validTo >= coalesce(:validFrom, p.validTo))
            """)
    boolean existsOverlapping(@Param("priceListId") Long priceListId,
                              @Param("productId") Long productId,
                              @Param("validFrom") LocalDate validFrom,
                              @Param("validTo") LocalDate validTo,
                              @Param("excludeId") Long excludeId);
}
