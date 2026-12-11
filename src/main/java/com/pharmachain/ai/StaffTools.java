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
 * Copilot staff-directory tool. Only offered to ADMIN users, and re-checks the role itself.
 *
 * Every method runs read-only SELECTs with bound parameters and a row limit; results pass through
 * {@link CompactResultConverter} so they fit the model's token budget.
 */
@Component
public class StaffTools {

    private static final String S = "pharma_manufacturing.";

    private final JdbcTemplate jdbc;

    public StaffTools(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private List<Map<String, Object>> rows(String sql, Object... args) {
        return AiRows.normalize(jdbc.queryForList(sql, args));
    }

    @Tool(resultConverter = CompactResultConverter.class, description = "Staff directory: employees with department, role, facility, shift, status and manager. "
            + "Only available to ADMIN users (same rule as the Staff Directory page).")
    public Object getStaff(
            @ToolParam(description = "Department filter, e.g. 'Quality Control'", required = false) String department,
            @ToolParam(description = "Part of the employee name or id", required = false) String name,
            @ToolParam(description = "Maximum rows (default 25, max 200)", required = false) Integer limit) {
        if (!AiRows.hasRole("ADMIN")) {
            Map<String, Object> denied = new LinkedHashMap<>();
            denied.put("error", "Staff records are restricted to ADMIN users. Tell the user to ask an administrator.");
            return denied;
        }
        StringBuilder sql = new StringBuilder(
                "SELECT emp_id, emp_name, department, role, facility_id, shift, status, hire_date, email, phone, reporting_to, salary_grade"
                        + " FROM " + S + "employee_master WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!AiRows.isBlank(department)) {
            sql.append(" AND department ILIKE ?");
            args.add(AiRows.like(department));
        }
        if (!AiRows.isBlank(name)) {
            sql.append(" AND (emp_name ILIKE ? OR emp_id ILIKE ?)");
            args.add(AiRows.like(name));
            args.add(AiRows.like(name));
        }
        sql.append(" ORDER BY emp_name LIMIT ").append(AiRows.limit(limit, 25, 200));
        return rows(sql.toString(), args.toArray());
    }
}
