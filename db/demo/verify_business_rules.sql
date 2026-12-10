-- =====================================================================
-- verify_business_rules.sql
-- Self-checking test of the happy path + recall flow. Everything runs in
-- one transaction that is ROLLED BACK at the end, so your data is untouched.
-- Prints "ALL BUSINESS RULE CHECKS PASSED" or stops at the first failure.
--
--   psql -h localhost -U postgres -d pharmachain -v ON_ERROR_STOP=1 -f db/demo/verify_business_rules.sql
-- =====================================================================
SET search_path TO pharma_manufacturing;
BEGIN;

DO $$
DECLARE
    v_status  TEXT;
    v_account VARCHAR(11);
    v_item    BIGINT;
    v_stock   NUMERIC;
    v_serial  TEXT;
    v_blocked BOOLEAN;
BEGIN
    SELECT Account_No INTO v_account FROM Account_Master ORDER BY Account_No LIMIT 1;

    -- 1. New batch starts Under Test
    INSERT INTO Batch (Batch_No, Batch_Size, Mfg_Date, Exp_Date, Product_ID, Stock_Qty, UT_Q_A, Facility_ID)
    VALUES (8801, 1000, CURRENT_DATE - 10, CURRENT_DATE + 365, 'PRD001', 1000, 'UT', 'FAC001');

    -- 2. A sale before QC must be blocked
    INSERT INTO Transactions VALUES (880101, CURRENT_DATE, 'INR', 'sell', FALSE, v_account, 100);
    v_blocked := FALSE;
    BEGIN
        INSERT INTO FG_Transaction VALUES (880101, 8801, 10, 100);
    EXCEPTION WHEN OTHERS THEN v_blocked := TRUE;
    END;
    ASSERT v_blocked, 'sale of an untested batch was NOT blocked';

    -- 3. QC PASSED -> status QA (awaiting QA release); still not sellable
    INSERT INTO Product_Quality_Check VALUES ('PQC8801', 8801, CURRENT_DATE, 'Test Analyst', 10, 'Final', 'Assay', '95-105%', 'PASSED', 'EMP001');
    SELECT UT_Q_A INTO v_status FROM Batch WHERE Batch_No = 8801;
    ASSERT v_status = 'QA', 'after QC PASSED status should be QA, got ' || v_status;
    v_blocked := FALSE;
    BEGIN
        INSERT INTO FG_Transaction VALUES (880101, 8801, 10, 100);
    EXCEPTION WHEN OTHERS THEN v_blocked := TRUE;
    END;
    ASSERT v_blocked, 'sale before QA release was NOT blocked';

    -- 4. QA release (what POST /batches/8801/qa-release does) -> sale works
    UPDATE Batch SET UT_Q_A = 'A' WHERE Batch_No = 8801 AND UT_Q_A = 'QA';
    INSERT INTO FG_Transaction VALUES (880101, 8801, 400, 100);

    -- 5. Overselling the remaining 600 units is blocked
    INSERT INTO Transactions VALUES (880102, CURRENT_DATE, 'INR', 'sell', FALSE, v_account, 100);
    v_blocked := FALSE;
    BEGIN
        INSERT INTO FG_Transaction VALUES (880102, 8801, 601, 100);
    EXCEPTION WHEN OTHERS THEN v_blocked := TRUE;
    END;
    ASSERT v_blocked, 'oversell was NOT blocked';
    INSERT INTO FG_Transaction VALUES (880102, 8801, 600, 100);   -- exactly the rest is fine

    -- 6. Sales lines are immutable
    v_blocked := FALSE;
    BEGIN
        UPDATE FG_Transaction SET Sale_Qty = 1 WHERE Invoice_No = 880101;
    EXCEPTION WHEN OTHERS THEN v_blocked := TRUE;
    END;
    ASSERT v_blocked, 'editing a sales line was NOT blocked';

    -- 7. Dispensing a lot down to exactly zero is allowed
    SELECT Item_ID, Stock INTO v_item, v_stock FROM Warehouse WHERE Stock > 0 ORDER BY Item_ID LIMIT 1;
    INSERT INTO Material_Dispensing VALUES (8801, v_item, v_stock);
    SELECT Stock INTO v_stock FROM Warehouse WHERE Item_ID = v_item;
    ASSERT v_stock = 0, 'stock should be 0 after dispensing all of it';

    -- 8. Recall: status R, serials RECALLED, further sales blocked
    INSERT INTO Batch (Batch_No, Batch_Size, Mfg_Date, Exp_Date, Product_ID, Stock_Qty, UT_Q_A, Facility_ID)
    VALUES (8802, 500, CURRENT_DATE - 10, CURRENT_DATE + 365, 'PRD001', 500, 'UT', 'FAC001');
    INSERT INTO Product_Quality_Check VALUES ('PQC8802', 8802, CURRENT_DATE, 'Test Analyst', 10, 'Final', 'Assay', '95-105%', 'PASSED', 'EMP001');
    UPDATE Batch SET UT_Q_A = 'A' WHERE Batch_No = 8802;
    INSERT INTO Product_Serialization (Serial_No, Batch_No) VALUES ('test-serial-8802', 8802);
    CALL execute_product_recall('REC-TEST-8802', 8802, 'verification test');
    SELECT UT_Q_A INTO v_status FROM Batch WHERE Batch_No = 8802;
    ASSERT v_status = 'R', 'recalled batch status should be R, got ' || v_status;
    SELECT Status INTO v_serial FROM Product_Serialization WHERE Serial_No = 'test-serial-8802';
    ASSERT v_serial = 'RECALLED', 'serial of recalled batch should be RECALLED, got ' || v_serial;
    INSERT INTO Transactions VALUES (880103, CURRENT_DATE, 'INR', 'sell', FALSE, v_account, 100);
    v_blocked := FALSE;
    BEGIN
        INSERT INTO FG_Transaction VALUES (880103, 8802, 1, 100);
    EXCEPTION WHEN OTHERS THEN v_blocked := TRUE;
    END;
    ASSERT v_blocked, 'sale of a RECALLED batch was NOT blocked';

    -- 9. Second recall of the same batch is refused (IoT duplicates)
    v_blocked := FALSE;
    BEGIN
        CALL execute_product_recall('REC-TEST-8802B', 8802, 'duplicate');
    EXCEPTION WHEN OTHERS THEN v_blocked := TRUE;
    END;
    ASSERT v_blocked, 'duplicate recall was NOT refused';

    -- 10. Expired batch cannot be sold
    INSERT INTO Batch (Batch_No, Batch_Size, Mfg_Date, Exp_Date, Product_ID, Stock_Qty, UT_Q_A, Facility_ID)
    VALUES (8803, 500, '2020-01-01', '2021-01-01', 'PRD001', 500, 'UT', 'FAC001');
    INSERT INTO Product_Quality_Check VALUES ('PQC8803', 8803, '2020-01-05', 'Test Analyst', 10, 'Final', 'Assay', '95-105%', 'PASSED', 'EMP001');
    UPDATE Batch SET UT_Q_A = 'A' WHERE Batch_No = 8803;
    INSERT INTO Transactions VALUES (880104, CURRENT_DATE, 'INR', 'sell', FALSE, v_account, 100);
    v_blocked := FALSE;
    BEGIN
        INSERT INTO FG_Transaction VALUES (880104, 8803, 1, 100);
    EXCEPTION WHEN OTHERS THEN v_blocked := TRUE;
    END;
    ASSERT v_blocked, 'sale of an EXPIRED batch was NOT blocked';

    -- 11. Historical production logs stay valid (calibration checked at Start_Time)
    INSERT INTO Production_Log (Batch_No, Equipment_ID, Emp_ID, Process_Stage, Start_Time, End_Time)
    SELECT 8801, Equipment_ID, 'EMP001', 'Test', Last_Calibration_Date + 1, Last_Calibration_Date + 2
    FROM Equipment_Master ORDER BY Equipment_ID LIMIT 1;

    -- 12. Audit ledger is append-only
    v_blocked := FALSE;
    BEGIN
        UPDATE audit_ledger SET action = 'TAMPERED';
    EXCEPTION WHEN OTHERS THEN v_blocked := TRUE;
    END;
    ASSERT v_blocked, 'editing the audit ledger was NOT blocked';

    -- 13. Batches with GMP records cannot be hard-deleted
    v_blocked := FALSE;
    BEGIN
        DELETE FROM Batch WHERE Batch_No = 8801;
    EXCEPTION WHEN OTHERS THEN v_blocked := TRUE;
    END;
    ASSERT v_blocked, 'deleting a batch with QC/sales records was NOT blocked';

    RAISE NOTICE 'ALL BUSINESS RULE CHECKS PASSED (13/13)';
END $$;

ROLLBACK;
