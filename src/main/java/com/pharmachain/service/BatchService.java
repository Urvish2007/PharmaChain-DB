package com.pharmachain.service;

import com.pharmachain.dto.request.CreateBatchRequest;
import com.pharmachain.dto.request.DispenseMaterialRequest;
import com.pharmachain.entity.Batch;
import com.pharmachain.entity.MaterialDispensing;
import com.pharmachain.entity.MaterialDispensingId;
import com.pharmachain.entity.Warehouse;
import com.pharmachain.exception.BusinessRuleViolationException;
import com.pharmachain.exception.ResourceNotFoundException;
import com.pharmachain.repository.BatchRepository;
import com.pharmachain.repository.MaterialDispensingRepository;
import com.pharmachain.repository.WarehouseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BatchService {

    private final BatchRepository batchRepository;
    private final WarehouseRepository warehouseRepository;
    private final MaterialDispensingRepository dispensingRepository;
    private final AuditLedgerService auditLedgerService;
    private final FacilityResolver facilityResolver;

    public List<Batch> findAll() {
        return batchRepository.findAll();
    }

    public Batch findById(Long batchNo) {
        return batchRepository.findById(batchNo)
                .orElseThrow(() -> ResourceNotFoundException.forId("Batch", batchNo));
    }

    public List<MaterialDispensing> dispensingHistory(Long batchNo) {
        return dispensingRepository.findByIdBatchNo(batchNo);
    }

    /**
     * Creates a production batch. Mfg/Exp date rules are re-validated here for a fast, friendly
     * error, but trg_strict_batch_dates on the Batch table is what actually guarantees they can
     * never be violated - even by a direct SQL client that bypasses this API entirely.
     *
     * <p>The existsById check below matters more than it looks: batchNo is client-supplied, so
     * Spring Data's save() would call merge() (not persist()) on a duplicate id and silently
     * UPDATE the existing batch's dates/stock instead of failing - this turns that into a
     * clear 422 up front instead.
     */
    @Transactional
    public Batch createBatch(CreateBatchRequest request) {
        if (batchRepository.existsById(request.batchNo())) {
            throw new BusinessRuleViolationException("Batch '" + request.batchNo() + "' already exists");
        }
        if (request.mfgDate().isAfter(java.time.LocalDate.now())) {
            throw new BusinessRuleViolationException(
                    "Manufacturing date cannot be in the future: " + request.mfgDate());
        }
        if (request.expDate().isBefore(request.mfgDate().plusMonths(6))) {
            throw new BusinessRuleViolationException(
                    "Expiry date must be at least 6 months after the manufacturing date");
        }

        Batch batch = Batch.builder()
                .batchNo(request.batchNo())
                .batchSize(request.batchSize())
                .mfgDate(request.mfgDate())
                .expDate(request.expDate())
                .productId(request.productId())
                .stockQty(request.stockQty() != null ? request.stockQty() : request.batchSize())
                .utQA("UT")
                .facility(facilityResolver.resolve(request.facilityId()))
                .build();
        // saveAndFlush: the INSERT (and trg_strict_batch_dates) runs now, so a rejected batch
        // can never be written to the audit ledger as if it had been created.
        Batch savedBatch = batchRepository.saveAndFlush(batch);
        
        auditLedgerService.logAction("CREATE_BATCH", "Batch", savedBatch.getBatchNo().toString(), request);
        return savedBatch;
    }

    /**
     * Issues raw material from a warehouse lot to a batch. The actual stock check and deduction
     * happens inside Postgres (trg_deduct_stock_on_dispense) - this pre-check exists purely to
     * return a fast, specific error instead of waiting for the round-trip to fail.
     *
     * <p>The existsById check below is not just about a friendly error message: batchNo+itemId
     * is a client-supplied composite key, so a second dispense for the same pair would make
     * save() call merge() and silently UPDATE quantity_issued - and because
     * trg_deduct_stock_on_dispense only fires on INSERT, that update would NOT re-adjust
     * Warehouse.stock, silently drifting the stock ledger from reality. If more material is
     * needed for the same batch, it has to come from a different warehouse lot.
     */
    @Transactional
    public MaterialDispensing dispenseMaterial(DispenseMaterialRequest request) {
        findById(request.batchNo());
        Warehouse lot = warehouseRepository.findById(request.itemId())
                .orElseThrow(() -> ResourceNotFoundException.forId("Warehouse item", request.itemId()));

        MaterialDispensingId dispensingId = MaterialDispensingId.builder()
                .batchNo(request.batchNo())
                .itemId(request.itemId())
                .build();
        if (dispensingRepository.existsById(dispensingId)) {
            throw new BusinessRuleViolationException(
                    "Material has already been dispensed from item %d to batch %d - dispense from a different lot instead"
                            .formatted(request.itemId(), request.batchNo()));
        }

        if ("R".equals(lot.getUtQA())) {
            throw new BusinessRuleViolationException(
                    "Warehouse item %d was rejected by material QC and cannot be dispensed".formatted(request.itemId()));
        }

        if (lot.getStock().compareTo(request.quantityIssued()) < 0) {
            throw new BusinessRuleViolationException(
                    "Not enough stock: item %d has %s units left, requested %s"
                            .formatted(request.itemId(), lot.getStock(), request.quantityIssued()));
        }

        MaterialDispensing dispensing = MaterialDispensing.builder()
                .id(dispensingId)
                .quantityIssued(request.quantityIssued())
                .build();
        // trg_deduct_stock_on_dispense fires here and decrements Warehouse.stock atomically.
        MaterialDispensing savedDispensing = dispensingRepository.saveAndFlush(dispensing);
        
        auditLedgerService.logAction("DISPENSE_MATERIAL", "MaterialDispensing", 
            request.batchNo() + "-" + request.itemId(), request);
            
        return savedDispensing;
    }

    @Transactional
    public Batch updateBatch(Long batchNo, CreateBatchRequest request) {
        Batch batch = findById(batchNo);
        if (request.mfgDate().isAfter(java.time.LocalDate.now())) {
            throw new BusinessRuleViolationException(
                    "Manufacturing date cannot be in the future: " + request.mfgDate());
        }
        if (request.expDate().isBefore(request.mfgDate().plusMonths(6))) {
            throw new BusinessRuleViolationException(
                    "Expiry date must be at least 6 months after the manufacturing date");
        }

        batch.setBatchSize(request.batchSize());
        batch.setMfgDate(request.mfgDate());
        batch.setExpDate(request.expDate());
        batch.setProductId(request.productId());
        if (request.stockQty() != null) {
            batch.setStockQty(request.stockQty());
        }
        if (request.facilityId() != null && !request.facilityId().isBlank()) {
            batch.setFacility(facilityResolver.resolve(request.facilityId()));
        }
        Batch saved = batchRepository.saveAndFlush(batch);
        auditLedgerService.logAction("UPDATE_BATCH", "Batch", batchNo.toString(), request);
        return saved;
    }

    /**
     * QA release: QA -> A. A batch only reaches QA when a PASSED product QC report is saved
     * (trg_sync_product_qa), so a batch can never be released without passing QC.
     */
    @Transactional
    public Batch releaseQA(Long batchNo) {
        Batch batch = findById(batchNo);
        if (!"QA".equals(batch.getUtQA())) {
            throw new BusinessRuleViolationException(
                    "Only a batch that has passed QC (status QA) can be released. Current status: " + batch.getUtQA());
        }
        batch.setUtQA("A");
        Batch saved = batchRepository.saveAndFlush(batch);
        auditLedgerService.logAction("QA_RELEASE", "Batch", batchNo.toString(), "QA -> A");
        return saved;
    }

    /**
     * Hard delete is only possible for a batch with no GMP records (QC reports, dispensing,
     * production logs, sales, recalls, serials) - the foreign keys are ON DELETE RESTRICT, so
     * Postgres refuses otherwise and the client gets a 422 explaining why.
     */
    @Transactional
    public void deleteBatch(Long batchNo) {
        Batch batch = findById(batchNo);
        batchRepository.delete(batch);
        batchRepository.flush();
        auditLedgerService.logAction("DELETE_BATCH", "Batch", batchNo.toString(), null);
    }
}
