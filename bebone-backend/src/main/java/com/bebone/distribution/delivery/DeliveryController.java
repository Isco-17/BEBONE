package com.bebone.distribution.delivery;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/consignments/{consignmentId}")
@Tag(name = "Distribution Delivery", description = "Delivery attempts and proof of delivery")
public class DeliveryController {
    private final DeliveryService service;
    public DeliveryController(DeliveryService service) { this.service = service; }

    @PostMapping("/delivery-attempts")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record delivery attempt (distribution:deliver)")
    public DeliveryDtos.AttemptResponse record(@PathVariable Long consignmentId, @Valid @RequestBody DeliveryDtos.CreateAttemptRequest request) {
        return service.recordAttempt(consignmentId, request);
    }

    @GetMapping("/delivery-attempts")
    @Operation(summary = "List delivery attempts (distribution:read)")
    public List<DeliveryDtos.AttemptResponse> list(@PathVariable Long consignmentId) { return service.listAttempts(consignmentId); }

    @GetMapping("/proofs-of-delivery")
    @Operation(summary = "List proof-of-delivery records (distribution:read)")
    public List<DeliveryDtos.PodResponse> pods(@PathVariable Long consignmentId) { return service.listPods(consignmentId); }
}
