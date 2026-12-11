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
 * Copilot tools for the supply side: raw materials, warehouse lots, facilities and stock transfers, equipment calibration and maintenance.
 *
 * Every method runs read-only SELECTs with bound parameters and a row limit; results pass through
 * {@link CompactResultConverter} so they fit the model's token budget.
 */
@Component
public class SupplyChainTools {

    private static final String S = "pharma_manufacturing.";

    private final JdbcTemplate jdbc;

    public SupplyChainTools(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private List<Map<String, Object>> rows(String sql, Object... args) {
        return AiRows.normalize(jdbc.queryForList(sql, args));
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Search raw materials (APIs, excipients, packaging): type, therapeutic category, storage "
            + "condition, shelf life, hazardous/inflammable flags, reorder level, total stock across all lots, "
            + "which medicines use it and which suppliers have contracts for it.")
    public List<Map<String, Object>> searchMaterials(
            @ToolParam(description = "Part of the material name or id, e.g. 'paracetamol', 'MAT001'", required = false) String query,
            @ToolParam(description = "Maximum rows (default 25, max 200)", required = false) Integer limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT m.material_id, m.material_name, m.material_type, m.therapeutic_category, m.material_state,"
                        + " m.storage_condition, m.shelf_life, m.ishazardous, m.isinflammable, m.uom, m.reorder_level,"
                        + " COALESCE((SELECT sum(w.stock) FROM " + S + "warehouse w WHERE w.material_id = m.material_id), 0) AS total_stock,"
                        + " (SELECT string_agg(DISTINCT p.product_name, ', ') FROM " + S + "formula_master f"
                        + "   JOIN " + S + "product_master p ON p.product_id = f.product_id WHERE f.material_id = m.material_id) AS used_in,"
                        + " (SELECT string_agg(a.account_name || ' @ ' || c.agreed_price || ' until ' || c.valid_until, '; ')"
                        + "   FROM " + S + "supplier_contract c JOIN " + S + "account_master a ON a.account_no = c.account_no"
                        + "   WHERE c.material_id = m.material_id) AS supplier_contracts"
                        + " FROM " + S + "material_master m WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!AiRows.isBlank(query)) {
            sql.append(" AND (m.material_name ILIKE ? OR m.material_id ILIKE ?)");
            args.add(AiRows.like(query));
            args.add(AiRows.like(query));
        }
        sql.append(" ORDER BY m.material_name LIMIT ").append(AiRows.limit(limit, 25, 200));
        return rows(sql.toString(), args.toArray());
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Get warehouse stock lots: lot (item id), material, facility, QC status of the lot, stock, "
            + "reorder level and the purchase invoice it came from. Filter by material name, facility, or only "
            + "lots at/below reorder level.")
    public List<Map<String, Object>> getWarehouseStock(
            @ToolParam(description = "Part of the material name", required = false) String materialName,
            @ToolParam(description = "Facility id, e.g. FAC001", required = false) String facilityId,
            @ToolParam(description = "true = only lots at or below their reorder level", required = false) Boolean belowReorderOnly,
            @ToolParam(description = "Maximum rows (default 25, max 200)", required = false) Integer limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT w.item_id, w.material_id, m.material_name, m.material_type, w.facility_id, w.ut_q_a AS lot_status,"
                        + " w.stock, m.uom, m.reorder_level, (w.stock <= m.reorder_level) AS below_reorder, w.invoice_no AS purchase_invoice"
                        + " FROM " + S + "warehouse w JOIN " + S + "material_master m ON m.material_id = w.material_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!AiRows.isBlank(materialName)) {
            sql.append(" AND m.material_name ILIKE ?");
            args.add(AiRows.like(materialName));
        }
        if (!AiRows.isBlank(facilityId)) {
            sql.append(" AND w.facility_id = ?");
            args.add(facilityId.trim().toUpperCase());
        }
        if (Boolean.TRUE.equals(belowReorderOnly)) {
            sql.append(" AND w.stock <= m.reorder_level");
        }
        sql.append(" ORDER BY m.material_name, w.item_id LIMIT ").append(AiRows.limit(limit, 25, 200));
        return rows(sql.toString(), args.toArray());
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "List facilities (plants and warehouses) with location, batch and stock counts, plus recent "
            + "stock transfers between facilities (status, material, quantity, dates).")
    public Map<String, Object> getFacilitiesAndTransfers() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("facilities", rows(
                "SELECT f.facility_id, f.facility_name, f.location, f.facility_type,"
                        + " (SELECT count(*) FROM " + S + "batch b WHERE b.facility_id = f.facility_id) AS batches,"
                        + " (SELECT count(*) FROM " + S + "warehouse w WHERE w.facility_id = f.facility_id) AS warehouse_lots,"
                        + " (SELECT count(*) FROM " + S + "equipment_master e WHERE e.facility_id = f.facility_id) AS equipment"
                        + " FROM " + S + "facility_master f ORDER BY f.facility_id"));
        out.put("recentTransfers", rows(
                "SELECT t.transfer_id, t.from_facility_id, t.to_facility_id, t.material_id, m.material_name, t.quantity, t.status,"
                        + " t.transfer_date, t.receive_date"
                        + " FROM " + S + "stock_transfer t LEFT JOIN " + S + "material_master m ON m.material_id = t.material_id"
                        + " ORDER BY t.transfer_date DESC NULLS LAST LIMIT 50"));
        return out;
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "List equipment with type, facility, status, last calibration date, next calibration due "
            + "date, whether it is overdue, and maintenance history cost. Use for calibration and GMP equipment questions.")
    public List<Map<String, Object>> getEquipmentStatus(
            @ToolParam(description = "true = only equipment whose calibration is overdue", required = false) Boolean overdueOnly) {
        String sql = "SELECT e.equipment_id, e.equipment_name, e.equipment_type, e.facility_id, e.status,"
                + " e.last_calibration_date, e.calibration_frequency_days,"
                + " (e.last_calibration_date + e.calibration_frequency_days * INTERVAL '1 day')::date AS calibration_due,"
                + " ((e.last_calibration_date + e.calibration_frequency_days * INTERVAL '1 day')::date < current_date) AS overdue,"
                + " (SELECT count(*) FROM " + S + "maintenance_log l WHERE l.equipment_id = e.equipment_id) AS maintenance_jobs,"
                + " (SELECT COALESCE(sum(l.cost), 0) FROM " + S + "maintenance_log l WHERE l.equipment_id = e.equipment_id) AS maintenance_cost"
                + " FROM " + S + "equipment_master e";
        if (Boolean.TRUE.equals(overdueOnly)) {
            sql += " WHERE (e.last_calibration_date + e.calibration_frequency_days * INTERVAL '1 day')::date < current_date";
        }
        return rows(sql + " ORDER BY calibration_due LIMIT 200");
    }
}
