package com.bebone.procurement;

import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.UnitOfMeasure;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.NotFoundException;
import com.bebone.procurement.common.ProcurementProperties;
import com.bebone.procurement.common.ProcurementQuantityService;
import com.bebone.procurement.purchaseorder.PurchaseOrder;
import com.bebone.procurement.purchaseorder.PurchaseOrderLine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProcurementRulesTest {

    @Test
    void poTotalsUseDecimalArithmeticAndConfiguredTaxRate() {
        PurchaseOrder po = new PurchaseOrder("PO-1", 1L, null, java.time.LocalDate.now(),
                java.time.LocalDate.now().plusDays(7), "UGX", null, null, 1L);
        po.addLine(new PurchaseOrderLine(10L, new BigDecimal("3.5000"), new BigDecimal("2500.2500"), 1L, null));
        po.addLine(new PurchaseOrderLine(11L, new BigDecimal("2"), new BigDecimal("1000"), 1L, null));
        po.setTaxRatePercent(new BigDecimal("18.0000"));
        po.recalculateTotals();

        assertEquals(0, new BigDecimal("10750.8750").compareTo(po.getSubtotal()));
        assertEquals(0, new BigDecimal("1935.1575").compareTo(po.getTaxAmount()));
        assertEquals(0, new BigDecimal("12686.0325").compareTo(po.getTotalAmount()));
    }

    @Test
    void poLineStatusReflectsReceiptsAndReversals() {
        PurchaseOrderLine line = new PurchaseOrderLine(10L, new BigDecimal("10"), new BigDecimal("100"), 1L, null);
        assertEquals(PurchaseOrderLine.LineStatus.OPEN, line.getLineStatus());
        line.addReceived(new BigDecimal("4"));
        assertEquals(PurchaseOrderLine.LineStatus.PARTIALLY_RECEIVED, line.getLineStatus());
        assertEquals(0, new BigDecimal("6").compareTo(line.outstandingQuantity()));
        line.addReceived(new BigDecimal("6"));
        assertEquals(PurchaseOrderLine.LineStatus.RECEIVED, line.getLineStatus());
        line.subtractReceived(new BigDecimal("6"));
        assertEquals(PurchaseOrderLine.LineStatus.PARTIALLY_RECEIVED, line.getLineStatus());
        assertEquals(0, new BigDecimal("4").compareTo(line.getReceivedQuantity()));
    }

    @Test
    void poLifecycleMethodsEnforceStateAndAmendmentCount() {
        PurchaseOrder po = new PurchaseOrder("PO-2", 1L, null, java.time.LocalDate.now(),
                java.time.LocalDate.now().plusDays(7), "UGX", null, null, 1L);
        po.submitForApproval();
        assertEquals(PurchaseOrder.Status.PENDING_APPROVAL, po.getStatus());
        po.returnForCorrection();
        assertEquals(PurchaseOrder.Status.DRAFT, po.getStatus());
        po.submitForApproval();
        po.approve(9L);
        po.issue(9L);
        po.recordAmendment();
        assertEquals(1, po.getAmendmentCount());
        po.submitForApproval();
        assertEquals(PurchaseOrder.Status.PENDING_APPROVAL, po.getStatus());
        po.approve(10L);
        po.close(10L, "No longer required");
        assertEquals(PurchaseOrder.Status.CLOSED, po.getStatus());
        assertEquals("No longer required", po.getCloseReason());
    }

    @Test
    void quantityConversionUsesCatalogueFactorAndDimension() {
        ProductRepository products = mock(ProductRepository.class);
        UnitOfMeasureRepository units = mock(UnitOfMeasureRepository.class);
        Product product = mock(Product.class);
        when(product.getBaseUomId()).thenReturn(1L);
        when(products.findById(10L)).thenReturn(Optional.of(product));
        UnitOfMeasure base = new UnitOfMeasure("BTL", "Bottle", "count", BigDecimal.ONE);
        UnitOfMeasure carton = new UnitOfMeasure("CTN", "Carton", "count", new BigDecimal("12.000000"));
        UnitOfMeasure crate = new UnitOfMeasure("CRS", "Crate", "volume", new BigDecimal("6.000000"));
        when(units.findById(1L)).thenReturn(Optional.of(base));
        when(units.findById(2L)).thenReturn(Optional.of(carton));
        when(units.findById(3L)).thenReturn(Optional.of(crate));
        ProcurementQuantityService service = new ProcurementQuantityService(products, units);

        assertEquals(0, new BigDecimal("36.0000").compareTo(service.toBaseQuantity(10L, 2L, new BigDecimal("3"))));
        assertEquals(0, new BigDecimal("5.0000").compareTo(service.toBaseQuantity(10L, 1L, new BigDecimal("5"))));
        assertEquals(0, new BigDecimal("5.0000").compareTo(service.toBaseQuantity(10L, null, new BigDecimal("5"))));
        assertThrows(IllegalArgumentException.class, () -> service.toBaseQuantity(10L, 3L, new BigDecimal("1")));
        assertThrows(IllegalArgumentException.class, () -> service.toBaseQuantity(10L, 2L, new BigDecimal("-1")));
        when(products.findById(99L)).thenReturn(Optional.empty());
        assertThrows(NotFoundException.class, () -> service.toBaseQuantity(99L, null, BigDecimal.ONE));
    }

    @Test
    void procurementPropertiesProvideVerifiedBusinessDefaults() {
        ProcurementProperties properties = new ProcurementProperties();
        assertEquals("UGX", properties.getOperatingCurrency());
        assertEquals(0, BigDecimal.ZERO.compareTo(properties.getTaxRatePercent()));
        assertTrue(properties.isAllowDirectPurchase());
        assertTrue(properties.isAllowOverDeliveryOverride());
        assertTrue(properties.isAllowPostedGrnReversal());
    }
}
