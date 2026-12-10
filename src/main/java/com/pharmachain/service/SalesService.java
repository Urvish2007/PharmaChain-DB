package com.pharmachain.service;

import com.pharmachain.dto.request.RecordSaleRequest;
import com.pharmachain.entity.FgTransaction;
import com.pharmachain.entity.FgTransactionId;
import com.pharmachain.entity.Transaction;
import com.pharmachain.exception.BusinessRuleViolationException;
import com.pharmachain.repository.FgTransactionRepository;
import com.pharmachain.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records a finished-goods sale as one atomic operation: a 'sell' row in Transactions, then the
 * FG_Transaction line. The second insert is where trg_prevent_bad_sales runs - a batch that
 * hasn't passed QC (or has no QC record at all) makes this whole method roll back with the
 * trigger's message surfaced as an HTTP 422 by GlobalExceptionHandler.
 */
@Service
@RequiredArgsConstructor
public class SalesService {

    private final TransactionRepository transactionRepository;
    private final FgTransactionRepository fgTransactionRepository;
    private final AuditLedgerService auditLedgerService;

    /**
     * invoiceNo is client-supplied and Transactions is a single shared table for both buy and
     * sell rows, so save() would call merge() (not persist()) on a duplicate id - silently
     * overwriting an unrelated existing invoice (even one from a *purchase*) instead of failing.
     * Since invoiceNo is checked here before anything is written, and this is the only place
     * FG_Transaction rows get created, a duplicate (invoiceNo, batchNo) FG_Transaction line
     * can't occur without also tripping this same check first.
     */
    @Transactional
    public FgTransaction recordSale(RecordSaleRequest request) {
        if (transactionRepository.existsById(request.invoiceNo())) {
            throw new BusinessRuleViolationException("Invoice '" + request.invoiceNo() + "' already exists");
        }

        Transaction transaction = Transaction.builder()
                .invoiceNo(request.invoiceNo())
                .transactionDate(request.transactionDate())
                .currency(request.currency())
                .transactionType("sell")
                .paidReceived(Boolean.FALSE)
                .accountNo(request.accountNo())
                .totalValue(request.totalValue())
                .build();
        transactionRepository.saveAndFlush(transaction);

        FgTransaction sale = FgTransaction.builder()
                .id(FgTransactionId.builder()
                        .invoiceNo(request.invoiceNo())
                        .batchNo(request.batchNo())
                        .build())
                .saleQty(request.saleQty())
                .val(request.totalValue())
                .build();
        // saveAndFlush: trg_prevent_bad_sales (QC result, QA release, expiry, unsold stock)
        // runs here, inside this method, so a rejected sale is never written to the ledger.
        FgTransaction saved = fgTransactionRepository.saveAndFlush(sale);
        auditLedgerService.logAction("RECORD_SALE", "FgTransaction",
                request.invoiceNo() + "-" + request.batchNo(), request);
        return saved;
    }
}
