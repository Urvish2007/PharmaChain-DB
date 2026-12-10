package com.pharmachain.service;

import com.pharmachain.dto.request.InitiateRecallRequest;
import com.pharmachain.entity.ProductRecall;
import com.pharmachain.exception.ResourceNotFoundException;
import com.pharmachain.repository.ProductRecallRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.util.List;

/**
 * Initiates an emergency recall by calling the execute_product_recall stored procedure
 * directly, rather than re-implementing its logic in Java. The procedure atomically:
 * inserts the Product_Recall row, zeroes out Batch.stock_qty, and flips the batch's
 * Product_Quality_Check.results to 'RECALLED' - all three in a single database transaction.
 * Spring Data JPA has no first-class support for calling PostgreSQL PROCEDUREs (as opposed
 * to FUNCTIONs), so this uses a plain JDBC CallableStatement via JdbcTemplate.
 */
@Service
@RequiredArgsConstructor
public class RecallService {

    private final JdbcTemplate jdbcTemplate;
    private final ProductRecallRepository recallRepository;
    private final DatabaseUserContext databaseUserContext;
    private final AuditLedgerService auditLedgerService;

    @Transactional
    public void initiateRecall(InitiateRecallRequest request) {
        // so the QC audit trail records who flipped the lab results to RECALLED
        databaseUserContext.apply();
        jdbcTemplate.execute((ConnectionCallback<Void>) connection -> {
            // Plain CALL, not the JDBC {call ...} escape: with PgJDBC's default
            // escapeSyntaxCallMode=select, {call x(...)} is rewritten to "SELECT * FROM x(...)",
            // which PostgreSQL rejects for a PROCEDURE ("... is a procedure").
            try (PreparedStatement cs = connection.prepareStatement(
                    "CALL pharma_manufacturing.execute_product_recall(?, ?, ?)")) {
                cs.setString(1, request.recallId());
                cs.setLong(2, request.batchNo());
                cs.setString(3, request.reason());
                cs.execute();
            }
            return null;
        });
        auditLedgerService.logAction("INITIATE_RECALL", "Batch", request.batchNo().toString(), request);
    }

    public List<ProductRecall> findAll() {
        return recallRepository.findAll();
    }

    public ProductRecall findById(String recallId) {
        return recallRepository.findById(recallId)
                .orElseThrow(() -> ResourceNotFoundException.forId("Recall", recallId));
    }
}
