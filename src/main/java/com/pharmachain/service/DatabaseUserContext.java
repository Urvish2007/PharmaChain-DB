package com.pharmachain.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Tells PostgreSQL which application user is acting, for the current transaction only
 * (set_config(..., true) is transaction-local). The QC audit trigger (track_qc_changes) reads
 * it via current_setting('app.user'), so QC_Audit_Log.Changed_By records the real person -
 * a 21 CFR Part 11 requirement - instead of the shared database role.
 *
 * Must be called inside an open transaction; JdbcTemplate then runs on the same connection
 * as JPA (JpaTransactionManager exposes it).
 */
@Component
@RequiredArgsConstructor
public class DatabaseUserContext {

    private final JdbcTemplate jdbcTemplate;

    public void apply() {
        jdbcTemplate.queryForObject("SELECT set_config('app.user', ?, true)", String.class, currentUsername());
    }

    public static String currentUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal())) {
            return authentication.getName();
        }
        return "System";
    }
}
