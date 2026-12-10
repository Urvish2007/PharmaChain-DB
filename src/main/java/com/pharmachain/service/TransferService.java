package com.pharmachain.service;

import com.pharmachain.entity.FacilityMaster;
import com.pharmachain.entity.MaterialMaster;
import com.pharmachain.entity.StockTransfer;
import com.pharmachain.entity.Warehouse;
import com.pharmachain.exception.BusinessRuleViolationException;
import com.pharmachain.exception.ResourceNotFoundException;
import com.pharmachain.repository.FacilityMasterRepository;
import com.pharmachain.repository.MaterialMasterRepository;
import com.pharmachain.repository.StockTransferRepository;
import com.pharmachain.repository.WarehouseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Moves raw-material stock between facilities in two steps: initiate (stock leaves the
 * source lot, status IN_TRANSIT) and receive (stock lands in a lot at the destination).
 */
@Service
@RequiredArgsConstructor
public class TransferService {

    /** Material lot statuses that may leave the building: approved by material QC. */
    private static final Set<String> TRANSFERABLE_STATUSES = Set.of("QA", "A");

    private final StockTransferRepository stockTransferRepository;
    private final FacilityMasterRepository facilityMasterRepository;
    private final MaterialMasterRepository materialMasterRepository;
    private final WarehouseRepository warehouseRepository;
    private final AuditLedgerService auditLedgerService;

    @Transactional
    public StockTransfer initiateTransfer(String fromFacilityId, String toFacilityId, String materialId,
                                         Long sourceInvoiceNo, BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new BusinessRuleViolationException("Transfer quantity must be greater than zero");
        }
        if (fromFacilityId.equals(toFacilityId)) {
            throw new BusinessRuleViolationException("Source and destination facility must be different");
        }

        FacilityMaster from = facilityMasterRepository.findById(fromFacilityId)
                .orElseThrow(() -> ResourceNotFoundException.forId("Facility", fromFacilityId));
        FacilityMaster to = facilityMasterRepository.findById(toFacilityId)
                .orElseThrow(() -> ResourceNotFoundException.forId("Facility", toFacilityId));
        MaterialMaster material = materialMasterRepository.findById(materialId)
                .orElseThrow(() -> ResourceNotFoundException.forId("Material", materialId));

        Warehouse sourceStock = warehouseRepository
                .findByMaterialIdAndInvoiceNoAndFacilityFacilityId(materialId, sourceInvoiceNo, fromFacilityId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No stock of material '%s' from invoice %d at facility '%s'"
                                .formatted(materialId, sourceInvoiceNo, fromFacilityId)));

        if (!TRANSFERABLE_STATUSES.contains(sourceStock.getUtQA())) {
            throw new BusinessRuleViolationException(
                    "Only QC-approved stock can be transferred; this lot has status " + sourceStock.getUtQA());
        }
        if (sourceStock.getStock().compareTo(quantity) < 0) {
            throw new BusinessRuleViolationException(
                    "Insufficient stock in source facility: %s available, %s requested"
                            .formatted(sourceStock.getStock(), quantity));
        }

        sourceStock.setStock(sourceStock.getStock().subtract(quantity));
        warehouseRepository.save(sourceStock);

        StockTransfer transfer = new StockTransfer();
        // 20 chars max in the DB: "TRN-" + 16 hex characters of a random UUID (no collisions
        // between two requests in the same millisecond, unlike a timestamp-based id)
        transfer.setTransferId("TRN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase());
        transfer.setFromFacility(from);
        transfer.setToFacility(to);
        transfer.setMaterial(material);
        transfer.setQuantity(quantity);
        transfer.setStatus("IN_TRANSIT");

        StockTransfer saved = stockTransferRepository.saveAndFlush(transfer);
        auditLedgerService.logAction("INITIATE_TRANSFER", "StockTransfer", saved.getTransferId(), Map.of(
                "from", fromFacilityId, "to", toFacilityId, "materialId", materialId,
                "sourceInvoiceNo", sourceInvoiceNo, "quantity", quantity));
        return saved;
    }

    @Transactional
    public StockTransfer receiveTransfer(String transferId, Long targetInvoiceNo) {
        StockTransfer transfer = stockTransferRepository.findById(transferId)
                .orElseThrow(() -> ResourceNotFoundException.forId("Transfer", transferId));

        if (!"IN_TRANSIT".equals(transfer.getStatus())) {
            throw new BusinessRuleViolationException(
                    "Transfer " + transferId + " is not in transit (status " + transfer.getStatus() + ")");
        }

        FacilityMaster toFacility = transfer.getToFacility();
        MaterialMaster material = transfer.getMaterial();

        Warehouse targetStock = warehouseRepository
                .findByMaterialIdAndInvoiceNoAndFacilityFacilityId(material.getMaterialId(), targetInvoiceNo, toFacility.getFacilityId())
                .orElseGet(() -> {
                    Warehouse w = new Warehouse();
                    w.setMaterialId(material.getMaterialId());
                    w.setInvoiceNo(targetInvoiceNo);
                    w.setFacility(toFacility);
                    w.setUtQA("QA"); // only QC-approved stock can be sent (see initiateTransfer)
                    w.setStock(BigDecimal.ZERO);
                    return w;
                });

        targetStock.setStock(targetStock.getStock().add(transfer.getQuantity()));
        warehouseRepository.save(targetStock);

        transfer.setStatus("RECEIVED");
        transfer.setReceiveDate(LocalDateTime.now());
        StockTransfer saved = stockTransferRepository.saveAndFlush(transfer);
        auditLedgerService.logAction("RECEIVE_TRANSFER", "StockTransfer", transferId,
                Map.of("targetInvoiceNo", targetInvoiceNo));
        return saved;
    }
}
