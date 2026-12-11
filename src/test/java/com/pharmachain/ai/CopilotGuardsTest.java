package com.pharmachain.ai;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Plain unit tests (no Spring context, no database) for the copilot's safety guards. */
class CopilotGuardsTest {

    private final ReadOnlySqlTool sqlTool = new ReadOnlySqlTool(null);

    private static void signInAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "unit-test", "n/a", List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void customSqlIsLimitedToPrivilegedRoles() {
        signInAs("SALES");
        assertThat(sqlTool.check("SELECT 1")).isNotNull();
        signInAs("AUDITOR");
        assertThat(sqlTool.check("SELECT 1")).isNull();
    }

    @Test
    void customSqlAllowsPlainSelects() {
        signInAs("ADMIN");
        assertThat(sqlTool.check("SELECT * FROM pharma_manufacturing.batch")).isNull();
        assertThat(sqlTool.check("with x as (select 1) select * from x")).isNull();
        assertThat(sqlTool.check("SELECT * FROM pharma_manufacturing.employee_master")).isNull();
    }

    @Test
    void customSqlBlocksDangerousOrSensitiveQueries() {
        signInAs("ADMIN");
        List<String> blocked = List.of(
                "SELECT * FROM pharma_manufacturing.app_user",
                "SELECT * FROM \"app_user\"",
                "SELECT password_hash FROM x",
                "SELECT pg_read_file('/etc/passwd')",
                "SELECT 1; DROP TABLE pharma_manufacturing.batch",
                "DELETE FROM pharma_manufacturing.batch",
                "UPDATE pharma_manufacturing.batch SET stock_qty = 0",
                "SELECT query_to_xml('select 1', true, true, '')",
                "SELECT * FROM pharma_manufacturing.batch FOR UPDATE",
                "SELECT 1 -- comment",
                "SELECT set_config('a', 'b', false)",
                "SELECT nextval('s')",
                "");
        for (String sql : blocked) {
            assertThat(sqlTool.check(sql)).as(sql).isNotNull();
        }
    }

    @Test
    void staffTablesNeedAdminInCustomSql() {
        signInAs("AUDITOR");
        assertThat(sqlTool.check("SELECT * FROM pharma_manufacturing.employee_master")).isNotNull();
    }

    @Test
    void largeToolResultsAreShortenedButKeepTheirRowCount() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("batch_no", 5000 + i);
            row.put("product_name", "Parabufen");
            row.put("status", "A");
            rows.add(row);
        }
        String json = new CompactResultConverter().convert(rows, null);
        assertThat(json.length()).isLessThanOrEqualTo(CompactResultConverter.MAX_CHARS + 50);
        assertThat(json).contains("\"rowCount\":1000").contains("_note");
    }

    @Test
    void smallToolResultsAreUnchanged() {
        String json = new CompactResultConverter().convert(Map.of("answer", 42), null);
        assertThat(json).contains("42").doesNotContain("_note");
    }
}
