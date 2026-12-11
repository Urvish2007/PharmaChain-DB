package com.pharmachain.ai;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small helpers shared by the copilot's database tools.
 */
final class AiRows {

    /** Long text values (audit payloads, addresses) are cut to this many characters. */
    private static final int MAX_TEXT = 240;

    private AiRows() {
    }

    /**
     * JDBC hands back java.sql.Date / Timestamp / PGobject values, which JSON-serialise badly
     * (epoch numbers or nested objects). The model reads plain strings far better, so every
     * value that is not a number, boolean or string is turned into its text form.
     */
    static List<Map<String, Object>> normalize(List<Map<String, Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            out.add(normalize(row));
        }
        return out;
    }

    static Map<String, Object> normalize(Map<String, Object> row) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : row.entrySet()) {
            copy.put(e.getKey(), plain(e.getValue()));
        }
        return copy;
    }

    private static Object plain(Object v) {
        if (v == null || v instanceof Number || v instanceof Boolean) {
            return v;
        }
        if (v instanceof String str) {
            return str.length() > MAX_TEXT ? str.substring(0, MAX_TEXT) + "..." : str;
        }
        if (v instanceof Date || v instanceof TemporalAccessor) {
            return v.toString();
        }
        String str = String.valueOf(v);
        return str.length() > MAX_TEXT ? str.substring(0, MAX_TEXT) + "..." : str;
    }

    /** Clamps a model-supplied row limit to 1..max, defaulting when absent. */
    static int limit(Integer requested, int dflt, int max) {
        if (requested == null || requested < 1) {
            return dflt;
        }
        return Math.min(requested, max);
    }

    static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    static String like(String s) {
        return "%" + s.trim() + "%";
    }

    /** True when the signed-in user has the given role (authorities are "ROLE_<role>"). */
    static boolean hasRole(String role) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        for (GrantedAuthority authority : auth.getAuthorities()) {
            if (("ROLE_" + role).equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
