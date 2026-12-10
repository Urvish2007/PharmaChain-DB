package com.pharmachain.controller;

import com.pharmachain.dto.request.ESignatureRequest;
import com.pharmachain.service.ESignatureService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/signatures")
@RequiredArgsConstructor
public class ESignatureController {

    private final ESignatureService signatureService;

    // Every role that performs GMP actions can sign; AUDITOR is read-only by design
    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','QC_ANALYST','QUALITY_ASSURANCE','WAREHOUSE_MANAGER','PRODUCTION_SUPERVISOR')")
    public ResponseEntity<Map<String, String>> signRecord(@Valid @RequestBody ESignatureRequest request) {
        signatureService.signRecord(request);
        return ResponseEntity.ok(Map.of("message", "Electronic signature successfully verified and logged."));
    }
}
