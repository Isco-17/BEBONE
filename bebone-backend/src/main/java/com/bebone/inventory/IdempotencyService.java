package com.bebone.inventory;

import com.bebone.common.ConflictException;
import com.bebone.security.BeboneUserDetails;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class IdempotencyService {
    private final InventoryOperationRepository operations;
    private final ObjectMapper objectMapper;

    public IdempotencyService(InventoryOperationRepository operations, ObjectMapper objectMapper) {
        this.operations = operations;
        this.objectMapper = objectMapper;
    }

    public void register(String key, String operationType, Object payload, String resultReference) {
        if (key == null || key.isBlank()) return;
        String trimmed = key.trim();
        if (trimmed.length() > 100) {
            throw new IllegalArgumentException("Idempotency-Key must not exceed 100 characters");
        }
        String hash = hash(payload, operationType);
        Optional<InventoryOperation> existing = operations.findByIdempotencyKey(trimmed);
        if (existing.isPresent()) {
            InventoryOperation operation = existing.get();
            if (!operation.getRequestHash().equals(hash) || !operation.getOperationType().equals(operationType)) {
                throw new ConflictException("Idempotency-Key was already used for a different request");
            }
            throw new ConflictException("Duplicate request: operation already posted with reference "
                    + operation.getResultReference());
        }
        operations.save(new InventoryOperation(trimmed, operationType, hash, resultReference, actorId()));
    }

    public Optional<String> findExistingResult(String key, String operationType, Object payload) {
        if (key == null || key.isBlank()) return Optional.empty();
        String trimmed = key.trim();
        if (trimmed.length() > 100) throw new IllegalArgumentException("Idempotency-Key must not exceed 100 characters");
        String hash = hash(payload, operationType);
        Optional<InventoryOperation> existing = operations.findByIdempotencyKey(trimmed);
        if (existing.isEmpty()) return Optional.empty();
        InventoryOperation operation = existing.get();
        if (!operation.getRequestHash().equals(hash) || !operation.getOperationType().equals(operationType)) {
            throw new ConflictException("Idempotency-Key was already used for a different request");
        }
        return Optional.of(operation.getResultReference());
    }

    private String hash(Object payload, String operationType) {
        try {
            String serialized = operationType + ":" + objectMapper.writeValueAsString(payload);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(serialized.getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Unable to compute request hash", ex);
        }
    }

    private Long actorId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails user) return user.userId();
        throw new ConflictException("Authentication required");
    }
}
