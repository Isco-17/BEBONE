package com.bebone.finance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaymentReferenceRepository extends JpaRepository<PaymentReference, Long> {
    List<PaymentReference> findByInvoiceId(Long invoiceId);
}
