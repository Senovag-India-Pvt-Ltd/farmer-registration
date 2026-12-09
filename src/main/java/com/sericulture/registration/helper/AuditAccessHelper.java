package com.sericulture.registration.helper;

import lombok.extern.slf4j.Slf4j;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/** Role check for read-only audit history endpoints. */
@Slf4j
public final class AuditAccessHelper {

    private AuditAccessHelper() {
    }

    /**
     * @param allowedRoleIdsCsv comma-separated role IDs from configuration; empty means any logged-in user
     * @return true when the logged-in user's role (from the JWT) is allowed
     */
    public static boolean isAllowed(String allowedRoleIdsCsv) {
        Set<Long> allowed = Arrays.stream(allowedRoleIdsCsv == null ? new String[0] : allowedRoleIdsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::valueOf)
                .collect(Collectors.toSet());
        if (allowed.isEmpty()) {
            return true;
        }
        try {
            Long roleId = Util.getTokenValues().getRoleId();
            return roleId != null && allowed.contains(roleId);
        } catch (Exception e) {
            log.warn("Could not read role from token for audit history access check: {}", e.getMessage());
            return false;
        }
    }
}
