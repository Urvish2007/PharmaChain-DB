package com.pharmachain.service;

import com.pharmachain.dto.TrackingResponse;
import com.pharmachain.entity.Batch;
import com.pharmachain.entity.ProductMaster;
import com.pharmachain.entity.ProductQualityCheck;
import com.pharmachain.entity.ProductSerialization;
import com.pharmachain.exception.BusinessRuleViolationException;
import com.pharmachain.exception.ResourceNotFoundException;
import com.pharmachain.repository.BatchRepository;
import com.pharmachain.repository.ProductMasterRepository;
import com.pharmachain.repository.ProductQualityCheckRepository;
import com.pharmachain.repository.ProductSerializationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SerializationService {

    private final ProductSerializationRepository serializationRepository;
    private final BatchRepository batchRepository;
    private final ProductMasterRepository productMasterRepository;
    private final ProductQualityCheckRepository qcRepository;
    private final AuditLedgerService auditLedgerService;

    @Transactional
    public List<ProductSerialization> generateSerialNumbers(Long batchNo, int count) {
        Batch batch = batchRepository.findById(batchNo)
                .orElseThrow(() -> ResourceNotFoundException.forId("Batch", batchNo));

        if ("R".equals(batch.getUtQA())) {
            throw new BusinessRuleViolationException(
                    "Batch " + batchNo + " is rejected/recalled - serial numbers cannot be generated for it");
        }

        List<ProductSerialization> serials = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ProductSerialization ps = new ProductSerialization();
            ps.setSerialNo(UUID.randomUUID().toString());
            ps.setBatch(batch);
            ps.setStatus("ACTIVE");
            serials.add(ps);
        }
        List<ProductSerialization> saved = serializationRepository.saveAll(serials);
        auditLedgerService.logAction("GENERATE_SERIALS", "Batch", batchNo.toString(), "count=" + count);
        return saved;
    }

    @Transactional(readOnly = true)
    public TrackingResponse trackMedicine(String serialNo) {
        Optional<ProductSerialization> optSerial = serializationRepository.findById(serialNo);
        if (optSerial.isEmpty()) {
            return TrackingResponse.builder()
                    .serialNo(serialNo)
                    .authenticityStatus("Invalid / Counterfeit")
                    .build();
        }

        ProductSerialization ps = optSerial.get();
        Batch batch = ps.getBatch();

        String productName = "Unknown";
        if (batch.getProductId() != null) {
            Optional<ProductMaster> optProd = productMasterRepository.findById(batch.getProductId());
            if (optProd.isPresent()) {
                productName = optProd.get().getProductName();
            }
        }

        String qcStatus = "PENDING";
        List<ProductQualityCheck> qcList = qcRepository.findByBatchNoOrderByAnalysisDateDesc(batch.getBatchNo());
        if (!qcList.isEmpty()) {
            qcStatus = qcList.get(0).getResults(); // PASSED / FAILED / RECALLED
        }

        String authStatus;
        if ("RECALLED".equals(ps.getStatus()) || "RECALLED".equals(qcStatus)) {
            authStatus = "Recalled - do not use";
        } else if ("FAILED".equals(qcStatus) || "R".equals(batch.getUtQA())) {
            authStatus = "Quarantined (QC Failed)";
        } else if (batch.getExpDate() != null && batch.getExpDate().isBefore(LocalDate.now())) {
            authStatus = "Expired - do not use";
        } else if (!"A".equals(batch.getUtQA())) {
            authStatus = "Not yet released for sale";
        } else {
            authStatus = "Authentic";
        }

        return TrackingResponse.builder()
                .serialNo(serialNo)
                .authenticityStatus(authStatus)
                .batchNo(batch.getBatchNo())
                .productName(productName)
                .mfgDate(batch.getMfgDate())
                .expDate(batch.getExpDate())
                .qcStatus(qcStatus)
                .build();
    }
}
