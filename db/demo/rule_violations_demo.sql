-- =====================================================================
-- rule_violations_demo.sql
-- Classroom / viva demo: every statement here is EXPECTED to be rejected
-- by a business-rule trigger. Run it AFTER all db/0*.sql scripts:
--
--   psql -h localhost -U postgres -d pharmachain -f db/demo/rule_violations_demo.sql
--
-- Each block runs inside its own transaction that is rolled back, so the
-- demo never changes your data. Every block prints the error it got.
-- =====================================================================
SET search_path TO pharma_manufacturing;

DO $$
DECLARE
    v_account VARCHAR(11);
BEGIN
    SELECT Account_No INTO v_account FROM Account_Master ORDER BY Account_No LIMIT 1;

    -- 1. Over-dispensing raw material
    BEGIN
        INSERT INTO Material_Dispensing (Batch_No, Item_ID, Quantity_Issued) VALUES (5005, 2, 999999);
        RAISE NOTICE 'DEMO 1 NOT BLOCKED (unexpected)';
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'DEMO 1 blocked as expected: %', SQLERRM;
    END;

    -- 2. Selling a batch whose QC FAILED (5003)
    BEGIN
        INSERT INTO Transactions VALUES (990001, CURRENT_DATE, 'INR', 'sell', FALSE, v_account, 50000);
        INSERT INTO FG_Transaction (Invoice_No, Batch_No, Sale_Qty, Val) VALUES (990001, 5003, 1000, 50000.00);
        RAISE NOTICE 'DEMO 2 NOT BLOCKED (unexpected)';
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'DEMO 2 blocked as expected: %', SQLERRM;
    END;

    -- 3. Selling a batch that does not exist / was never tested (5000)
    BEGIN
        INSERT INTO Transactions VALUES (990002, CURRENT_DATE, 'INR', 'sell', FALSE, v_account, 50000);
        INSERT INTO FG_Transaction (Invoice_No, Batch_No, Sale_Qty, Val) VALUES (990002, 5000, 1000, 50000.00);
        RAISE NOTICE 'DEMO 3 NOT BLOCKED (unexpected)';
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'DEMO 3 blocked as expected: %', SQLERRM;
    END;

    -- 4. Selling a RECALLED batch (5004)
    BEGIN
        INSERT INTO Transactions VALUES (990003, CURRENT_DATE, 'INR', 'sell', FALSE, v_account, 100);
        INSERT INTO FG_Transaction (Invoice_No, Batch_No, Sale_Qty, Val) VALUES (990003, 5004, 1, 100.00);
        RAISE NOTICE 'DEMO 4 NOT BLOCKED (unexpected)';
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'DEMO 4 blocked as expected: %', SQLERRM;
    END;

    -- 5. Overselling a released batch (5001)
    BEGIN
        INSERT INTO Transactions VALUES (990004, CURRENT_DATE, 'INR', 'sell', FALSE, v_account, 100);
        INSERT INTO FG_Transaction (Invoice_No, Batch_No, Sale_Qty, Val) VALUES (990004, 5001, 9999999, 100.00);
        RAISE NOTICE 'DEMO 5 NOT BLOCKED (unexpected)';
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'DEMO 5 blocked as expected: %', SQLERRM;
    END;

    -- 6. Future manufacturing date
    BEGIN
        UPDATE Batch SET Mfg_Date = '2099-01-01' WHERE Batch_No = 5001;
        RAISE NOTICE 'DEMO 6 NOT BLOCKED (unexpected)';
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'DEMO 6 blocked as expected: %', SQLERRM;
    END;

    -- 7. Shelf life shorter than 6 months
    BEGIN
        INSERT INTO Batch (Batch_No, Batch_Size, Mfg_Date, Exp_Date, Product_ID, Stock_Qty, UT_Q_A, Facility_ID)
        VALUES (9999, 10000, '2024-01-01', '2024-02-01', 'PRD001', 10000, 'UT', 'FAC001');
        RAISE NOTICE 'DEMO 7 NOT BLOCKED (unexpected)';
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'DEMO 7 blocked as expected: %', SQLERRM;
    END;

    -- 8. Editing a dispensing record
    BEGIN
        UPDATE Material_Dispensing SET Quantity_Issued = 1 WHERE Batch_No = 5001 AND Item_ID = 7;
        RAISE NOTICE 'DEMO 8 NOT BLOCKED (unexpected)';
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'DEMO 8 blocked as expected: %', SQLERRM;
    END;

    -- 9. Deleting a batch that has QC / sales records
    BEGIN
        DELETE FROM Batch WHERE Batch_No = 5001;
        RAISE NOTICE 'DEMO 9 NOT BLOCKED (unexpected)';
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'DEMO 9 blocked as expected: %', SQLERRM;
    END;
END $$;

-- The QC audit trail: change a lab result inside a rolled-back transaction
BEGIN;
UPDATE Product_Quality_Check SET Results = 'FAILED' WHERE Report_ID = 'PQC001';
SELECT Report_ID, Action_Type, Old_Result, New_Result, Changed_By FROM QC_Audit_Log ORDER BY Audit_ID DESC LIMIT 1;
ROLLBACK;
