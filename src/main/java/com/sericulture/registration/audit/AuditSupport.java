package com.sericulture.registration.audit;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.action.spi.BeforeTransactionCompletionProcess;
import org.hibernate.event.spi.EventSource;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.sql.Types;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shared helpers for the Hibernate audit listeners (farmer, land details). */
@Slf4j
final class AuditSupport {

    static final int MAX_VALUE_LENGTH = 1000;

    private AuditSupport() {
    }

    /** Property name -> index in Hibernate's state arrays. */
    static Map<String, Integer> indexOf(String[] propertyNames) {
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < propertyNames.length; i++) {
            index.put(propertyNames[i], i);
        }
        return index;
    }

    static Object valueOf(Map<String, Integer> index, Object[] state, String property) {
        Integer i = index.get(property);
        return i == null || state == null ? null : state[i];
    }

    /** Text stored in the history table: dates as yyyy-MM-dd, booleans as Yes/No, blanks as null. */
    static String format(Object value) {
        if (value == null) {
            return null;
        }
        String text;
        if (value instanceof Date date) {
            text = new SimpleDateFormat("yyyy-MM-dd").format(date);
        } else if (value instanceof Boolean b) {
            text = b ? "Yes" : "No";
        } else {
            text = value.toString().trim();
        }
        return text.isEmpty() ? null : text;
    }

    /** User recorded on the entity by BaseEntity (@PrePersist / @PreUpdate), or SYSTEM. */
    static String changedBy(Map<String, Integer> index, Object[] state, String property) {
        Object value = valueOf(index, state, property);
        return value == null || value.toString().isBlank() ? "SYSTEM" : value.toString();
    }

    static String truncate(String value) {
        return value == null || value.length() <= MAX_VALUE_LENGTH ? value : value.substring(0, MAX_VALUE_LENGTH);
    }

    /** API path of the current request, e.g. /farmer-registration/v1/farmer/edit; null outside a request. */
    static String currentRequestUri() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            HttpServletRequest request = servletAttrs.getRequest();
            return request.getRequestURI();
        }
        return null;
    }

    /**
     * Inserts the rows just before the transaction commits, in the same transaction, using plain JDBC
     * (no extra flush). A failure is logged and never blocks the business save.
     * Each row's values are bound in order; a Long/Timestamp/String/null is supported.
     */
    static void insertBeforeCommit(EventSource session, String sql, List<Object[]> rows, String what) {
        if (rows.isEmpty()) {
            return;
        }
        session.getActionQueue().registerProcess((BeforeTransactionCompletionProcess) s ->
                s.doWork(connection -> {
                    try (PreparedStatement ps = connection.prepareStatement(sql)) {
                        for (Object[] row : rows) {
                            for (int i = 0; i < row.length; i++) {
                                Object v = row[i];
                                if (v == null) {
                                    ps.setNull(i + 1, Types.VARCHAR);
                                } else if (v instanceof Long l) {
                                    ps.setLong(i + 1, l);
                                } else if (v instanceof Timestamp t) {
                                    ps.setTimestamp(i + 1, t);
                                } else {
                                    ps.setString(i + 1, truncate(v.toString()));
                                }
                            }
                            ps.addBatch();
                        }
                        ps.executeBatch();
                    } catch (Exception e) {
                        log.error("Could not write {} change history: {}", what, e.getMessage());
                    }
                }));
    }
}
