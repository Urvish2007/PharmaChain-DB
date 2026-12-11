package com.pharmachain.ai;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Copilot tools that are always available: plant overview, medicines (with formula, batches, customers, recalls) and batches (search and complete history).
 *
 * Every method runs read-only SELECTs with bound parameters and a row limit; results pass through
 * {@link CompactResultConverter} so they fit the model's token budget.
 */
@Component
public class CoreDataTools {

    private static final String S = "pharma_manufacturing.";

    private final JdbcTemplate jdbc;

    public CoreDataTools(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private List<Map<String, Object>> rows(String sql, Object... args) {
        return AiRows.normalize(jdbc.queryForList(sql, args));
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Get a snapshot of the whole plant: today's date, how many medicines, batches, "
            + "materials, QC reports, sales invoices, recalls, facilities, equipment and serial numbers exist, "
            + "batches per status, and stock value overview. Call this first for broad questions such as "
            + "'give me an overview', 'how many products do we have' or 'what is the current status'.")
    public Map<String, Object> getDatabaseOverview() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("counts", AiRows.normalize(jdbc.queryForMap(
                "SELECT current_date AS today,"
                        + " (SELECT count(*) FROM " + S + "product_master) AS medicines,"
                        + " (SELECT count(*) FROM " + S + "batch) AS batches,"
                        + " (SELECT count(*) FROM " + S + "material_master) AS raw_materials,"
                        + " (SELECT count(*) FROM " + S + "warehouse) AS warehouse_lots,"
                        + " (SELECT count(*) FROM " + S + "product_quality_check) AS product_qc_reports,"
                        + " (SELECT count(*) FROM " + S + "material_quality_check) AS material_qc_reports,"
                        + " (SELECT count(*) FROM " + S + "transactions WHERE transaction_type = 'sell') AS sales_invoices,"
                        + " (SELECT count(*) FROM " + S + "transactions WHERE transaction_type = 'buy') AS purchase_invoices,"
                        + " (SELECT count(*) FROM " + S + "product_recall) AS recalls,"
                        + " (SELECT count(*) FROM " + S + "facility_master) AS facilities,"
                        + " (SELECT count(*) FROM " + S + "equipment_master) AS equipment,"
                        + " (SELECT count(*) FROM " + S + "account_master) AS customer_and_supplier_accounts,"
                        + " (SELECT count(*) FROM " + S + "product_serialization) AS serial_numbers,"
                        + " (SELECT count(*) FROM " + S + "audit_ledger) AS audit_ledger_entries")));
        out.put("batchesByStatus", rows(
                "SELECT ut_q_a AS status_code,"
                        + " CASE ut_q_a WHEN 'UT' THEN 'Under test' WHEN 'QA' THEN 'QC passed, awaiting QA release'"
                        + " WHEN 'A' THEN 'Released for sale' WHEN 'R' THEN 'Rejected / recalled'"
                        + " WHEN 'QU' THEN 'Quarantined' ELSE ut_q_a END AS meaning,"
                        + " count(*) AS batches"
                        + " FROM " + S + "batch GROUP BY ut_q_a ORDER BY batches DESC"));
        out.put("expiry", AiRows.normalize(jdbc.queryForMap(
                "SELECT count(*) FILTER (WHERE exp_date < current_date) AS expired_batches,"
                        + " count(*) FILTER (WHERE exp_date BETWEEN current_date AND current_date + 30) AS expiring_within_30_days,"
                        + " count(*) FILTER (WHERE exp_date BETWEEN current_date AND current_date + 90) AS expiring_within_90_days"
                        + " FROM " + S + "batch")));
        out.put("productsByType", rows(
                "SELECT product_type, count(*) AS medicines FROM " + S + "product_master"
                        + " GROUP BY product_type ORDER BY medicines DESC"));
        return out;
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Search the medicines (finished products) the plant makes, by brand name, generic name, "
            + "product id or dosage form (Tablet, Capsule, Syrup, Injection...). Returns each medicine with its "
            + "generic name, form, packing, branded/generic, number of batches, total units produced and units "
            + "sold. Leave both filters empty to list all medicines.")
    public List<Map<String, Object>> searchMedicines(
            @ToolParam(description = "Part of the brand name, generic name or product id, e.g. 'para', 'Omeprazole', 'PRD002'", required = false) String query,
            @ToolParam(description = "Dosage form filter, e.g. 'Tablet', 'Capsule', 'Syrup'", required = false) String productType,
            @ToolParam(description = "Maximum rows (default 30, max 200)", required = false) Integer limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT p.product_id, p.product_name, p.generic_name, p.product_type, p.packing_type, p.packing_size,"
                        + " p.genericorbranded, p.salableorsample,"
                        + " count(b.batch_no) AS batches, COALESCE(sum(b.stock_qty), 0) AS units_produced,"
                        + " (SELECT COALESCE(sum(f.sale_qty), 0) FROM " + S + "fg_transaction f JOIN " + S + "batch b2 ON b2.batch_no = f.batch_no"
                        + "   WHERE b2.product_id = p.product_id) AS units_sold"
                        + " FROM " + S + "product_master p LEFT JOIN " + S + "batch b ON b.product_id = p.product_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!AiRows.isBlank(query)) {
            sql.append(" AND (p.product_name ILIKE ? OR p.generic_name ILIKE ? OR p.product_id ILIKE ?)");
            args.add(AiRows.like(query));
            args.add(AiRows.like(query));
            args.add(AiRows.like(query));
        }
        if (!AiRows.isBlank(productType)) {
            sql.append(" AND p.product_type ILIKE ?");
            args.add(AiRows.like(productType));
        }
        sql.append(" GROUP BY p.product_id ORDER BY p.product_name LIMIT ").append(AiRows.limit(limit, 30, 200));
        return rows(sql.toString(), args.toArray());
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Get everything about ONE medicine: product master data, its formula (which raw materials "
            + "and how many mg per tablet), every batch with status, dates, stock, units sold and latest QC result, "
            + "sales per customer and any recalls. Accepts a product id (PRD001) or a brand/generic name.")
    public Map<String, Object> getMedicineDetails(
            @ToolParam(description = "Product id, brand name or generic name, e.g. 'PRD001', 'Parabufen', 'Omeprazole'") String productIdOrName) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (AiRows.isBlank(productIdOrName)) {
            out.put("error", "Give a product id or a medicine name.");
            return out;
        }
        List<Map<String, Object>> matches = rows(
                "SELECT * FROM " + S + "product_master WHERE product_id ILIKE ? OR product_name ILIKE ? OR generic_name ILIKE ?"
                        + " ORDER BY (product_id ILIKE ?) DESC, (product_name ILIKE ?) DESC, product_name LIMIT 10",
                productIdOrName.trim(), AiRows.like(productIdOrName), AiRows.like(productIdOrName),
                productIdOrName.trim(), productIdOrName.trim());
        if (matches.isEmpty()) {
            out.put("error", "No medicine matches '" + productIdOrName + "'. Try searchMedicines.");
            return out;
        }
        Map<String, Object> product = matches.get(0);
        String productId = String.valueOf(product.get("product_id"));
        out.put("product", product);
        if (matches.size() > 1) {
            out.put("otherMatches", matches.subList(1, matches.size()));
        }
        out.put("formula", rows(
                "SELECT f.material_id, m.material_name, m.material_type, m.therapeutic_category, f.weight_per_tablet,"
                        + " m.uom, m.storage_condition, m.ishazardous, m.isinflammable"
                        + " FROM " + S + "formula_master f JOIN " + S + "material_master m ON m.material_id = f.material_id"
                        + " WHERE f.product_id = ? ORDER BY f.weight_per_tablet DESC", productId));
        out.put("batches", rows(
                "SELECT b.batch_no, b.ut_q_a AS status, b.mfg_date, b.exp_date, (b.exp_date < current_date) AS expired,"
                        + " b.batch_size, b.stock_qty, b.yield_percentage, b.facility_id,"
                        + " COALESCE((SELECT sum(f.sale_qty) FROM " + S + "fg_transaction f WHERE f.batch_no = b.batch_no), 0) AS units_sold,"
                        + " (SELECT q.results FROM " + S + "product_quality_check q WHERE q.batch_no = b.batch_no"
                        + "   ORDER BY q.analysis_date DESC, q.report_id DESC LIMIT 1) AS latest_qc"
                        + " FROM " + S + "batch b WHERE b.product_id = ? ORDER BY b.mfg_date DESC LIMIT 40", productId));
        out.put("salesByCustomer", rows(
                "SELECT a.account_no, a.account_name, a.account_type, sum(f.sale_qty) AS units, sum(f.val) AS value"
                        + " FROM " + S + "fg_transaction f JOIN " + S + "batch b ON b.batch_no = f.batch_no"
                        + " JOIN " + S + "transactions t ON t.invoice_no = f.invoice_no"
                        + " JOIN " + S + "account_master a ON a.account_no = t.account_no"
                        + " WHERE b.product_id = ? GROUP BY a.account_no, a.account_name, a.account_type ORDER BY value DESC LIMIT 25", productId));
        out.put("recalls", rows(
                "SELECT r.recall_id, r.batch_no, r.date_initiated, r.reason, r.qty_recalled"
                        + " FROM " + S + "product_recall r JOIN " + S + "batch b ON b.batch_no = r.batch_no"
                        + " WHERE b.product_id = ? ORDER BY r.date_initiated DESC", productId));
        return out;
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Find production batches with any combination of filters: status code (UT, QA, A, R, QU), "
            + "medicine name, facility, expired or not, expiring within N days. Returns batch number, medicine, "
            + "status, dates, stock, units sold, unsold units and latest QC result.")
    public List<Map<String, Object>> searchBatches(
            @ToolParam(description = "Status code: UT, QA, A, R or QU", required = false) String status,
            @ToolParam(description = "Part of the medicine brand or generic name", required = false) String medicineName,
            @ToolParam(description = "Facility id, e.g. FAC001", required = false) String facilityId,
            @ToolParam(description = "true = only expired batches, false = only not-yet-expired", required = false) Boolean expired,
            @ToolParam(description = "Only batches expiring within this many days from today", required = false) Integer expiringWithinDays,
            @ToolParam(description = "Maximum rows (default 25, max 200)", required = false) Integer limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT b.batch_no, p.product_name, p.generic_name, b.ut_q_a AS status, b.mfg_date, b.exp_date,"
                        + " (b.exp_date - current_date) AS days_to_expiry, b.stock_qty, b.facility_id,"
                        + " COALESCE((SELECT sum(f.sale_qty) FROM " + S + "fg_transaction f WHERE f.batch_no = b.batch_no), 0) AS units_sold,"
                        + " b.stock_qty - COALESCE((SELECT sum(f.sale_qty) FROM " + S + "fg_transaction f WHERE f.batch_no = b.batch_no), 0) AS unsold,"
                        + " (SELECT q.results FROM " + S + "product_quality_check q WHERE q.batch_no = b.batch_no"
                        + "   ORDER BY q.analysis_date DESC, q.report_id DESC LIMIT 1) AS latest_qc"
                        + " FROM " + S + "batch b JOIN " + S + "product_master p ON p.product_id = b.product_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!AiRows.isBlank(status)) {
            sql.append(" AND b.ut_q_a = ?");
            args.add(status.trim().toUpperCase());
        }
        if (!AiRows.isBlank(medicineName)) {
            sql.append(" AND (p.product_name ILIKE ? OR p.generic_name ILIKE ?)");
            args.add(AiRows.like(medicineName));
            args.add(AiRows.like(medicineName));
        }
        if (!AiRows.isBlank(facilityId)) {
            sql.append(" AND b.facility_id = ?");
            args.add(facilityId.trim().toUpperCase());
        }
        if (expired != null) {
            sql.append(expired ? " AND b.exp_date < current_date" : " AND b.exp_date >= current_date");
        }
        if (expiringWithinDays != null && expiringWithinDays >= 0) {
            sql.append(" AND b.exp_date BETWEEN current_date AND current_date + ?");
            args.add(expiringWithinDays);
        }
        sql.append(" ORDER BY b.exp_date LIMIT ").append(AiRows.limit(limit, 25, 200));
        return rows(sql.toString(), args.toArray());
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Get the COMPLETE history of one batch: medicine, facility, status, every QC report, "
            + "raw materials dispensed (which lot, how much), production steps (equipment, operator, times), "
            + "every sale (invoice, date, customer, quantity, value), recalls, serial-number counts and the "
            + "audit-ledger entries that mention it. Use for 'trace batch X', 'why is batch X blocked', "
            + "'who bought batch X'.")
    public Map<String, Object> getBatchFullHistory(
            @ToolParam(description = "Batch number, e.g. 5001") Long batchNo) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> batch = rows(
                "SELECT b.*, p.product_name, p.generic_name, p.product_type, f.facility_name, f.location,"
                        + " (b.exp_date < current_date) AS expired"
                        + " FROM " + S + "batch b JOIN " + S + "product_master p ON p.product_id = b.product_id"
                        + " LEFT JOIN " + S + "facility_master f ON f.facility_id = b.facility_id WHERE b.batch_no = ?", batchNo);
        if (batch.isEmpty()) {
            out.put("error", "Batch " + batchNo + " does not exist.");
            return out;
        }
        out.put("batch", batch.get(0));
        out.put("qualityChecks", rows(
                "SELECT report_id, analysis_date, analyst_name, process_state, test, limits, results, emp_id"
                        + " FROM " + S + "product_quality_check WHERE batch_no = ? ORDER BY analysis_date DESC", batchNo));
        out.put("qcChangeLog", rows(
                "SELECT l.report_id, l.action_type, l.old_result, l.new_result, l.changed_by, l.change_date"
                        + " FROM " + S + "qc_audit_log l JOIN " + S + "product_quality_check q ON q.report_id = l.report_id"
                        + " WHERE q.batch_no = ? ORDER BY l.change_date DESC", batchNo));
        out.put("materialsDispensed", rows(
                "SELECT d.item_id AS warehouse_lot, w.material_id, m.material_name, d.quantity_issued, m.uom, w.ut_q_a AS lot_status"
                        + " FROM " + S + "material_dispensing d JOIN " + S + "warehouse w ON w.item_id = d.item_id"
                        + " JOIN " + S + "material_master m ON m.material_id = w.material_id WHERE d.batch_no = ?", batchNo));
        out.put("productionSteps", rows(
                "SELECT l.process_stage, l.start_time, l.end_time, l.equipment_id, e.equipment_name, l.emp_id"
                        + " FROM " + S + "production_log l LEFT JOIN " + S + "equipment_master e ON e.equipment_id = l.equipment_id"
                        + " WHERE l.batch_no = ? ORDER BY l.start_time", batchNo));
        out.put("sales", rows(
                "SELECT f.invoice_no, t.transaction_date, a.account_name AS customer, a.account_type, f.sale_qty, f.val, t.currency, t.paid_received"
                        + " FROM " + S + "fg_transaction f JOIN " + S + "transactions t ON t.invoice_no = f.invoice_no"
                        + " LEFT JOIN " + S + "account_master a ON a.account_no = t.account_no"
                        + " WHERE f.batch_no = ? ORDER BY t.transaction_date", batchNo));
        out.put("recalls", rows(
                "SELECT recall_id, date_initiated, reason, qty_recalled FROM " + S + "product_recall WHERE batch_no = ?", batchNo));
        out.put("serialNumbers", rows(
                "SELECT status, count(*) AS packs FROM " + S + "product_serialization WHERE batch_no = ? GROUP BY status", batchNo));
        out.put("auditLedger", rows(
                "SELECT action, performed_by, timestamp, data_payload FROM " + S + "audit_ledger"
                        + " WHERE entity_id = ? OR entity_id LIKE ? ORDER BY id DESC LIMIT 25",
                String.valueOf(batchNo), batchNo + "-%"));
        return out;
    }
}
