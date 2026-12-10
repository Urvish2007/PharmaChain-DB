-- =====================================================================
-- 03_fda_compliance_triggers.sql
-- Run AFTER 01_schema_and_data.sql and 02_security_schema.sql.
--
-- The sale, batch-date and dispensing rules are defined once, in
-- 01_schema_and_data.sql. Older versions of this file redefined them
-- with a different status vocabulary ('A' vs 'QA'), which blocked every
-- sale. The block below removes those old duplicates if an existing
-- database still has them, so this file is safe to re-run.
-- =====================================================================
SET search_path TO pharma_manufacturing;

DROP TRIGGER IF EXISTS trg_prevent_future_mfg_date ON Batch;
DROP FUNCTION IF EXISTS check_mfg_date();
DROP TRIGGER IF EXISTS trg_prevent_sale_without_qc ON FG_Transaction;
DROP FUNCTION IF EXISTS check_qc_before_sale();
DROP FUNCTION IF EXISTS deduct_stock_on_dispense();

-- ---------------------------------------------------------------------
-- Rule: Prevent use of uncalibrated equipment.
-- Checked against the production step's own Start_Time (not today's
-- date), so historical logs that were valid when they happened stay
-- valid forever.
-- ---------------------------------------------------------------------
CREATE OR REPLACE FUNCTION fn_prevent_uncalibrated_equipment()
RETURNS TRIGGER AS $$
DECLARE
    v_last_calibration DATE;
    v_freq_days        NUMERIC(10);
    v_due              DATE;
BEGIN
    IF NEW.Equipment_ID IS NOT NULL THEN
        SELECT Last_Calibration_Date, Calibration_Frequency_Days
        INTO v_last_calibration, v_freq_days
        FROM Equipment_Master
        WHERE Equipment_ID = NEW.Equipment_ID;

        IF NOT FOUND THEN
            RAISE EXCEPTION 'FDA Compliance Violation: Equipment % does not exist.', NEW.Equipment_ID;
        END IF;

        v_due := (v_last_calibration + (v_freq_days * INTERVAL '1 day'))::date;

        IF v_due < NEW.Start_Time::date THEN
            RAISE EXCEPTION 'FDA Compliance Violation: Equipment % was past its calibration due date (Due: %) when this step started (%).',
                NEW.Equipment_ID, v_due, NEW.Start_Time;
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_prevent_uncalibrated_equipment ON Production_Log;
CREATE TRIGGER trg_prevent_uncalibrated_equipment
BEFORE INSERT OR UPDATE ON Production_Log
FOR EACH ROW
EXECUTE FUNCTION fn_prevent_uncalibrated_equipment();
