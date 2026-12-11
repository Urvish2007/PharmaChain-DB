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
 * Copilot tools for the commercial side: sales summaries and customer / supplier accounts.
 *
 * Every method runs read-only SELECTs with bound parameters and a row limit; results pass through
 * {@link CompactResultConverter} so they fit the model's token budget.
 */
@Component
public class SalesTools {

    private static final String S = "pharma_manufacturing.";

    private final JdbcTemplate jdbc;

    public SalesTools(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private List<Map<String, Object>> rows(String sql, Object... args) {
        return AiRows.normalize(jdbc.queryForList(sql, args));
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Summarise sales: totals (invoices, units, value), top medicines, top customers and the most "
            + "recent invoices, optionally limited to a date range, a medicine or a customer account.")
    public Map<String, Object> getSalesSummary(
            @ToolParam(description = "From date, YYYY-MM-DD", required = false) String fromDate,
            @ToolParam(description = "To date, YYYY-MM-DD", required = false) String toDate,
            @ToolParam(description = "Part of the medicine name", required = false) String medicineName,
            @ToolParam(description = "Customer account number or part of the customer name", required = false) String customer) {
        StringBuilder where = new StringBuilder(" WHERE t.transaction_type = 'sell'");
        List<Object> args = new ArrayList<>();
        if (!AiRows.isBlank(fromDate)) {
            where.append(" AND t.transaction_date >= CAST(? AS date)");
            args.add(fromDate.trim());
        }
        if (!AiRows.isBlank(toDate)) {
            where.append(" AND t.transaction_date <= CAST(? AS date)");
            args.add(toDate.trim());
        }
        if (!AiRows.isBlank(medicineName)) {
            where.append(" AND (p.product_name ILIKE ? OR p.generic_name ILIKE ?)");
            args.add(AiRows.like(medicineName));
            args.add(AiRows.like(medicineName));
        }
        if (!AiRows.isBlank(customer)) {
            where.append(" AND (a.account_no = ? OR a.account_name ILIKE ?)");
            args.add(customer.trim());
            args.add(AiRows.like(customer));
        }
        String from = " FROM " + S + "fg_transaction f JOIN " + S + "transactions t ON t.invoice_no = f.invoice_no"
                + " JOIN " + S + "batch b ON b.batch_no = f.batch_no JOIN " + S + "product_master p ON p.product_id = b.product_id"
                + " LEFT JOIN " + S + "account_master a ON a.account_no = t.account_no";
        Object[] a = args.toArray();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totals", AiRows.normalize(jdbc.queryForMap(
                "SELECT count(DISTINCT f.invoice_no) AS invoices, COALESCE(sum(f.sale_qty), 0) AS units, COALESCE(sum(f.val), 0) AS value,"
                        + " min(t.transaction_date) AS first_sale, max(t.transaction_date) AS last_sale" + from + where, a)));
        out.put("topMedicines", rows(
                "SELECT p.product_name, p.generic_name, sum(f.sale_qty) AS units, sum(f.val) AS value" + from + where
                        + " GROUP BY p.product_name, p.generic_name ORDER BY value DESC LIMIT 15", a));
        out.put("topCustomers", rows(
                "SELECT a.account_no, a.account_name, a.account_type, sum(f.sale_qty) AS units, sum(f.val) AS value" + from + where
                        + " GROUP BY a.account_no, a.account_name, a.account_type ORDER BY value DESC LIMIT 15", a));
        out.put("recentInvoices", rows(
                "SELECT f.invoice_no, t.transaction_date, a.account_name, p.product_name, f.batch_no, f.sale_qty, f.val, t.paid_received"
                        + from + where + " ORDER BY t.transaction_date DESC, f.invoice_no DESC LIMIT 20", a));
        return out;
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "List customer and supplier accounts (hospitals, distributors, suppliers) with contact "
            + "details, how much they bought or sold to us, and supplier contracts.")
    public List<Map<String, Object>> getAccounts(
            @ToolParam(description = "Part of the account name or the account number", required = false) String query,
            @ToolParam(description = "Account type filter, e.g. 'Customer', 'Supplier', 'Hospital'", required = false) String accountType,
            @ToolParam(description = "Maximum rows (default 25, max 200)", required = false) Integer limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT a.account_no, a.account_name, a.account_type, a.phone_no, a.address,"
                        + " COALESCE((SELECT sum(t.total_value) FROM " + S + "transactions t WHERE t.account_no = a.account_no AND t.transaction_type = 'sell'), 0) AS total_sales_value,"
                        + " COALESCE((SELECT sum(t.total_value) FROM " + S + "transactions t WHERE t.account_no = a.account_no AND t.transaction_type = 'buy'), 0) AS total_purchase_value,"
                        + " (SELECT count(*) FROM " + S + "supplier_contract c WHERE c.account_no = a.account_no) AS supplier_contracts"
                        + " FROM " + S + "account_master a WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!AiRows.isBlank(query)) {
            sql.append(" AND (a.account_name ILIKE ? OR a.account_no ILIKE ?)");
            args.add(AiRows.like(query));
            args.add(AiRows.like(query));
        }
        if (!AiRows.isBlank(accountType)) {
            sql.append(" AND a.account_type ILIKE ?");
            args.add(AiRows.like(accountType));
        }
        sql.append(" ORDER BY a.account_name LIMIT ").append(AiRows.limit(limit, 25, 200));
        return rows(sql.toString(), args.toArray());
    }
}
