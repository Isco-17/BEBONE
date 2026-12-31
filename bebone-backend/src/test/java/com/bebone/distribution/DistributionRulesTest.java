package com.bebone.distribution;

import com.bebone.distribution.consignment.Consignment;
import com.bebone.distribution.consignment.ConsignmentLine;
import com.bebone.distribution.fulfilment.FulfilmentTask;
import com.bebone.distribution.fulfilment.FulfilmentTaskLine;
import com.bebone.distribution.returns.ReturnCaseLine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class DistributionRulesTest {

    @Test
    void fulfilmentLineTracksPickShortagePackAndDispatchRemaining() {
        FulfilmentTask task = new FulfilmentTask("FT-1", 10L, 20L, null, "Demo", 99L);
        FulfilmentTaskLine line = new FulfilmentTaskLine(11L, 12L, 13L, new BigDecimal("10"));
        task.addLine(line);

        assertEquals(0, new BigDecimal("10").compareTo(line.remainingToPick()));
        line.pick(new BigDecimal("7"), new BigDecimal("3"), "Short 3");
        assertEquals(0, BigDecimal.ZERO.compareTo(line.remainingToPick()));
        assertEquals("Short 3", line.getNotes());

        line.pack(new BigDecimal("7"));
        assertEquals(0, BigDecimal.ZERO.compareTo(line.remainingToPack()));
        line.dispatch(new BigDecimal("5"));
        assertEquals(0, new BigDecimal("2").compareTo(line.remainingToDispatch()));
        assertEquals(FulfilmentTask.Status.PENDING, task.getStatus());
    }

    @Test
    void consignmentDeliveryReconcilesAcrossMultipleAttempts() {
        Consignment consignment = new Consignment("CON-1", 10L, 20L, 99L,
                "Carrier", "UG-1", "Driver", "+256700000000", "Lira", null, 99L);
        ConsignmentLine line = new ConsignmentLine(15L, 11L, 12L, 13L, new BigDecimal("8"), null);
        consignment.addLine(line);
        assertSame(consignment, line.getConsignment());

        line.markDispatched();
        assertEquals(0, new BigDecimal("8").compareTo(line.outstandingDelivery()));
        line.addDelivered(new BigDecimal("5"));
        assertEquals(0, new BigDecimal("3").compareTo(line.outstandingDelivery()));
        line.addDelivered(new BigDecimal("3"));
        assertEquals(0, BigDecimal.ZERO.compareTo(line.outstandingDelivery()));

        consignment.markReady();
        assertEquals(Consignment.Status.READY_FOR_DISPATCH, consignment.getStatus());
        consignment.markDispatched(99L, "DSP-1");
        assertEquals(Consignment.Status.DISPATCHED, consignment.getStatus());
        consignment.markPartiallyDelivered();
        assertEquals(Consignment.Status.PARTIALLY_DELIVERED, consignment.getStatus());
        consignment.markDelivered();
        assertEquals(Consignment.Status.DELIVERED, consignment.getStatus());
    }

    @Test
    void returnLineSeparatesInspectionDispositionFromPostedRestock() {
        ReturnCaseLine line = new ReturnCaseLine(11L, 15L, 12L, 13L, new BigDecimal("4"));
        line.receive(new BigDecimal("4"));
        assertEquals(0, BigDecimal.ZERO.compareTo(line.getApprovedRestockQuantity()));
        assertEquals(0, BigDecimal.ZERO.compareTo(line.getPostedRestockQuantity()));

        line.inspect(new BigDecimal("4"), ReturnCaseLine.Disposition.RESTOCK, new BigDecimal("2"), "2 sellable");
        assertEquals(0, new BigDecimal("4").compareTo(line.getInspectedQuantity()));
        assertEquals(0, new BigDecimal("2").compareTo(line.getApprovedRestockQuantity()));

        line.markPosted(77L, new BigDecimal("2"));
        assertEquals(77L, line.getInventoryMovementId());
        assertEquals(0, new BigDecimal("2").compareTo(line.getPostedRestockQuantity()));
    }
}
