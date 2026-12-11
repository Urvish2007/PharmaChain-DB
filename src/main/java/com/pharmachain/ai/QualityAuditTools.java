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
 * Copilot tools for quality and compliance: QC lab reports, recalls, the audit ledger / QC change log and serial-number verification.
 *
 * Every method runs read-only SELECTs with bound parameters and a row limit; results pass through
 * {@link CompactResultConverter} so they fit the model's token budget.
 */
@Component
public class QualityAuditTools {

    private static final String S = "pharma_manufacturing.";

    private final JdbcTemplate jdbc;

    public QualityAuditTools(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private List<Map<String, Object>> rows(String sql, Object... args) {
        return AiRows.normalize(jdbc.queryForList(sql, args));
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "List quality-control lab reports. type 'product' = finished-goods QC on batches, "
            + "type 'material' = raw-material QC on warehouse lots. Filter by result (PASSED, FAILED, RECALLED), "
            + "batch number or test name.")
    public List<Map<String, Object>> getQualityChecks(
            @ToolParam(description = "'product' (default) or 'material'", required = false) String type,
            @ToolParam(description = "PASSED, FAILED or RECALLED", required = false) String result,
            @ToolParam(description = "Batch number (product QC only)", required = false) Long batchNo,
            @ToolParam(description = "Part of the test name, e.g. 'dissolution', 'assay'", required = false) String test,
            @ToolParam(description = "Maximum rows (default 25, max 200)", required = false) Integer limit) {
        boolean material = "material".equalsIgnoreCase(type);
        StringBuilder sql = new StringBuilder(material
                ? "SELECT q.report_id, q.item_id AS warehouse_lot, m.material_name, q.analysis_date, q.analyst_name, q.test, q.limits, q.results"
                + " FROM " + S + "material_quality_check q LEFT JOIN " + S + "warehouse w ON w.item_id = q.item_id"
                + " LEFT JOIN " + S + "material_master m ON m.material_id = w.material_id WHERE 1 = 1"
                : "SELECT q.report_id, q.batch_no, p.product_name, q.analysis_date, q.analyst_name, q.process_state, q.test, q.limits, q.results"
                + " FROM " + S + "product_quality_check q LEFT JOIN " + S + "batch b ON b.batch_no = q.batch_no"
                + " LEFT JOIN " + S + "product_master p ON p.product_id = b.product_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!AiRows.isBlank(result)) {
            sql.append(" AND q.results = ?");
            args.add(result.trim().toUpperCase());
        }
        if (!material && batchNo != null) {
            sql.append(" AND q.batch_no = ?");
            args.add(batchNo);
        }
        if (!AiRows.isBlank(test)) {
            sql.append(" AND q.test ILIKE ?");
            args.add(AiRows.like(test));
        }
        sql.append(" ORDER BY q.analysis_date DESC LIMIT ").append(AiRows.limit(limit, 25, 200));
        return rows(sql.toString(), args.toArray());
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "List product recalls with medicine name, batch, date, reason and quantity recalled.")
    public List<Map<String, Object>> getRecalls(
            @ToolParam(description = "Only recalls of this batch number", required = false) Long batchNo) {
        String base = "SELECT r.recall_id, r.batch_no, p.product_name, r.date_initiated, r.reason, r.qty_recalled"
                + " FROM " + S + "product_recall r JOIN " + S + "batch b ON b.batch_no = r.batch_no"
                + " JOIN " + S + "product_master p ON p.product_id = b.product_id";
        return batchNo == null
                ? rows(base + " ORDER BY r.date_initiated DESC LIMIT 200")
                : rows(base + " WHERE r.batch_no = ? ORDER BY r.date_initiated DESC", batchNo);
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Read the tamper-evident audit ledger (who did what and when: batch creation, QC, QA release, "
            + "sales, recalls, transfers, e-signatures) and the QC result change log. Filter by entity id "
            + "(e.g. a batch number), action name or user.")
    public Map<String, Object> getAuditTrail(
            @ToolParam(description = "Entity id, e.g. a batch number or transfer id", required = false) String entityId,
            @ToolParam(description = "Action name, e.g. QA_RELEASE, RECORD_SALE, INITIATE_RECALL", required = false) String action,
            @ToolParam(description = "Username who performed the action", required = false) String performedBy,
            @ToolParam(description = "Maximum rows (default 30, max 200)", required = false) Integer limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, action, entity_name, entity_id, performed_by, timestamp, data_payload FROM " + S + "audit_ledger WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!AiRows.isBlank(entityId)) {
            sql.append(" AND (entity_id = ? OR entity_id LIKE ?)");
            args.add(entityId.trim());
            args.add(entityId.trim() + "-%");
        }
        if (!AiRows.isBlank(action)) {
            sql.append(" AND action ILIKE ?");
            args.add(AiRows.like(action));
        }
        if (!AiRows.isBlank(performedBy)) {
            sql.append(" AND performed_by ILIKE ?");
            args.add(AiRows.like(performedBy));
        }
        sql.append(" ORDER BY id DESC LIMIT ").append(AiRows.limit(limit, 30, 200));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ledger", rows(sql.toString(), args.toArray()));
        out.put("qcResultChanges", rows(
                "SELECT report_id, action_type, old_result, new_result, changed_by, change_date FROM " + S + "qc_audit_log"
                        + " ORDER BY change_date DESC LIMIT 30"));
        return out;
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Look up serial numbers: either one pack by its serial number (status, batch, medicine, "
            + "expiry, latest QC) or the status counts of all packs in a batch.")
    public List<Map<String, Object>> getSerialNumbers(
            @ToolParam(description = "One serial number to look up", required = false) String serialNo,
            @ToolParam(description = "Batch number to summarise", required = false) Long batchNo) {
        if (!AiRows.isBlank(serialNo)) {
            return rows(
                    "SELECT s.serial_no, s.status, s.created_at, s.batch_no, p.product_name, b.exp_date, b.ut_q_a AS batch_status,"
                            + " (SELECT q.results FROM " + S + "product_quality_check q WHERE q.batch_no = b.batch_no"
                            + "   ORDER BY q.analysis_date DESC LIMIT 1) AS latest_qc"
                            + " FROM " + S + "product_serialization s JOIN " + S + "batch b ON b.batch_no = s.batch_no"
                            + " JOIN " + S + "product_master p ON p.product_id = b.product_id WHERE s.serial_no = ?", serialNo.trim());
        }
        if (batchNo != null) {
            return rows("SELECT batch_no, status, count(*) AS packs FROM " + S + "product_serialization"
                    + " WHERE batch_no = ? GROUP BY batch_no, status", batchNo);
        }
        return rows("SELECT batch_no, status, count(*) AS packs FROM " + S + "product_serialization"
                + " GROUP BY batch_no, status ORDER BY batch_no LIMIT 100");
    }
}
