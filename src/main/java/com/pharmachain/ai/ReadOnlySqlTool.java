package com.pharmachain.ai;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Last-resort tool: lets the copilot answer questions none of the fixed tools cover by running
 * one SELECT of its own. Several independent guards apply:
 * <ul>
 *   <li>only ADMIN, AUDITOR and QUALITY_ASSURANCE users may use it;</li>
 *   <li>a single SELECT / WITH statement, no semicolons, no comments;</li>
 *   <li>a deny-list of system functions, catalogs and sensitive tables (app_user, passwords,
 *       staff unless ADMIN, file / large-object / dblink / dynamic-SQL helpers);</li>
 *   <li>it runs inside a READ ONLY transaction with a 5 second statement timeout and is
 *       always rolled back, and at most 200 rows are returned.</li>
 * </ul>
 */
@Component
public class ReadOnlySqlTool {

    private static final int MAX_ROWS = 200;

    private static final List<String> ALLOWED_ROLES = List.of("ADMIN", "AUDITOR", "QUALITY_ASSURANCE");

    /** Words that must never appear (checked after lower-casing and removing double quotes). */
    private static final Pattern DENY = Pattern.compile(
            "app_user|password|pg_|information_schema\\.(user|role|enabled)|lo_|dblink|copy\\b|xml|regclass|regproc"
                    + "|set_config|current_setting|u&|\\binto\\b|\\binsert\\b|\\bupdate\\b|\\bdelete\\b|\\bmerge\\b"
                    + "|\\bdrop\\b|\\balter\\b|\\bcreate\\b|\\btruncate\\b|\\bgrant\\b|\\brevoke\\b|\\bcall\\b|\\bdo\\b"
                    + "|\\bexecute\\b|\\bprepare\\b|\\blisten\\b|\\bnotify\\b|\\bvacuum\\b|\\banalyze\\b|\\bfor\\s+update\\b"
                    + "|\\bfor\\s+share\\b|\\block\\b|nextval|setval|txid|\\bsleep\\b");

    private final JdbcTemplate jdbc;

    public ReadOnlySqlTool(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Describe the database schema "
            + "pharma_manufacturing. Without a table name: every table and view with its column names. With a "
            + "table name: that table's columns and data types. Use before writing runReadOnlySql.")
    public Map<String, Object> describeDatabaseSchema(
            @ToolParam(description = "Optional table name, e.g. 'batch'", required = false) String tableName) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schema", "pharma_manufacturing");
        if (AiRows.isBlank(tableName)) {
            out.put("tables", AiRows.normalize(jdbc.queryForList(
                    "SELECT table_name, string_agg(column_name, ', ' ORDER BY ordinal_position) AS columns"
                            + " FROM information_schema.columns"
                            + " WHERE table_schema = 'pharma_manufacturing' AND table_name <> 'app_user'"
                            + " GROUP BY table_name ORDER BY table_name")));
        } else {
            out.put("columns", AiRows.normalize(jdbc.queryForList(
                    "SELECT column_name, data_type, is_nullable FROM information_schema.columns"
                            + " WHERE table_schema = 'pharma_manufacturing' AND table_name = ? AND table_name <> 'app_user'"
                            + " ORDER BY ordinal_position", tableName.trim().toLowerCase(Locale.ROOT))));
        }
        return out;
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Run ONE custom read-only PostgreSQL SELECT against schema pharma_manufacturing when none "
            + "of the other tools can answer (e.g. unusual aggregations, comparisons, rankings). Always qualify "
            + "tables as pharma_manufacturing.<table>; call describeDatabaseSchema first if unsure of column names. "
            + "Only SELECT/WITH, at most 200 rows, 5 second limit. Only ADMIN, AUDITOR and QUALITY_ASSURANCE users "
            + "may use it; if it is refused, answer with the other tools instead.")
    public Map<String, Object> runReadOnlySql(
            @ToolParam(description = "A single SELECT statement without a trailing semicolon") String sql) {
        Map<String, Object> out = new LinkedHashMap<>();
        String problem = check(sql);
        if (problem != null) {
            out.put("error", problem);
            return out;
        }
        String wrapped = "SELECT * FROM (" + sql.trim() + ") AS copilot_q LIMIT " + MAX_ROWS;
        try {
            List<Map<String, Object>> rows = jdbc.execute((Connection con) -> {
                boolean oldAutoCommit = con.getAutoCommit();
                boolean oldReadOnly = con.isReadOnly();
                con.setAutoCommit(false);
                con.setReadOnly(true);
                try (Statement st = con.createStatement()) {
                    st.execute("SET TRANSACTION READ ONLY");
                    st.execute("SET LOCAL statement_timeout = 5000");
                    st.setMaxRows(MAX_ROWS);
                    List<Map<String, Object>> result = new ArrayList<>();
                    try (ResultSet rs = st.executeQuery(wrapped)) {
                        ResultSetMetaData md = rs.getMetaData();
                        while (rs.next()) {
                            Map<String, Object> row = new LinkedHashMap<>();
                            for (int i = 1; i <= md.getColumnCount(); i++) {
                                row.put(md.getColumnLabel(i), rs.getObject(i));
                            }
                            result.add(row);
                        }
                    }
                    return result;
                } finally {
                    con.rollback();
                    con.setReadOnly(oldReadOnly);
                    con.setAutoCommit(oldAutoCommit);
                }
            });
            List<Map<String, Object>> safeRows = rows == null ? new ArrayList<>() : AiRows.normalize(rows);
            out.put("rowCount", safeRows.size());
            out.put("truncated", safeRows.size() >= MAX_ROWS);
            out.put("rows", safeRows);
        } catch (Exception e) {
            Throwable root = e;
            while (root.getCause() != null) {
                root = root.getCause();
            }
            out.put("error", "Query failed: " + root.getMessage()
                    + ". Fix the SQL (check names with describeDatabaseSchema) or use another tool.");
        }
        return out;
    }

    /** Returns null when the query may run, otherwise the reason it may not. */
    String check(String sql) {
        if (!hasAnyAllowedRole()) {
            return "Custom queries are limited to ADMIN, AUDITOR and QUALITY_ASSURANCE users. Use the other tools.";
        }
        if (AiRows.isBlank(sql)) {
            return "Empty query.";
        }
        String s = sql.trim().toLowerCase(Locale.ROOT).replace("\"", "");
        if (!(s.startsWith("select") || s.startsWith("with"))) {
            return "Only SELECT or WITH queries are allowed.";
        }
        if (s.contains(";") || s.contains("--") || s.contains("/*")) {
            return "Use a single statement with no semicolons or comments.";
        }
        if (DENY.matcher(s).find()) {
            return "This query touches something the copilot is not allowed to read or do.";
        }
        if (s.contains("employee_master") && !AiRows.hasRole("ADMIN")) {
            return "Staff records are restricted to ADMIN users.";
        }
        return null;
    }

    private static boolean hasAnyAllowedRole() {
        for (String role : ALLOWED_ROLES) {
            if (AiRows.hasRole(role)) {
                return true;
            }
        }
        return false;
    }
}
