package com.pharmachain.controller;

import com.pharmachain.dto.TrackingResponse;
import com.pharmachain.entity.ProductSerialization;
import com.pharmachain.service.SerializationService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Consumer-facing medicine authenticity check plus serial-number generation.
 * Both live under /api/v1 like every other controller; only /api/v1/public/** is open
 * without a JWT (see SecurityConfig).
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Validated
public class PublicTrackingController {

    /** Upper bound per call, so one request cannot exhaust memory or flood the table. */
    static final int MAX_SERIALS_PER_REQUEST = 10_000;

    private final SerializationService serializationService;

    // Public endpoint (no JWT required)
    @GetMapping("/public/tracking/{serialNo}")
    public ResponseEntity<TrackingResponse> trackMedicine(@PathVariable String serialNo) {
        TrackingResponse response = serializationService.trackMedicine(serialNo);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/serialization/generate/{batchNo}")
    @PreAuthorize("hasAnyRole('ADMIN','PRODUCTION_SUPERVISOR')")
    public ResponseEntity<List<ProductSerialization>> generateSerials(
            @PathVariable Long batchNo,
            @RequestParam(defaultValue = "10") @Min(1) @Max(MAX_SERIALS_PER_REQUEST) int count) {
        List<ProductSerialization> generated = serializationService.generateSerialNumbers(batchNo, count);
        return ResponseEntity.ok(generated);
    }
}
