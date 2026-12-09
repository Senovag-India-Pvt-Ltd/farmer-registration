package com.sericulture.registration.service;

import com.sericulture.registration.helper.AuditAccessHelper;
import com.sericulture.registration.model.api.farmer.FarmerHistoryResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read-only farmer change history (rows written by FarmerAuditListener). */
@Service
@Slf4j
public class FarmerHistoryService {

    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put("fruitsId", "FRUITS ID");
        LABELS.put("firstName", "First Name");
        LABELS.put("middleName", "Middle Name");
        LABELS.put("lastName", "Last Name");
        LABELS.put("nameKan", "Name (Kannada)");
        LABELS.put("fatherName", "Father/Husband Name");
        LABELS.put("fatherNameKan", "Father/Husband Name (Kannada)");
        LABELS.put("dob", "Date of Birth");
        LABELS.put("genderId", "Gender");
        LABELS.put("casteId", "Caste");
        LABELS.put("differentlyAbled", "Differently Abled");
        LABELS.put("minority", "Minority");
        LABELS.put("farmerTypeId", "Farmer Type");
        LABELS.put("landCategoryId", "Land Category");
        LABELS.put("totalLandHolding", "Total Land Holding");
        LABELS.put("mobileNumber", "Mobile Number");
        LABELS.put("aadhaarNumber", "Aadhaar Number");
        LABELS.put("epicNumber", "EPIC Number");
        LABELS.put("rationCardNumber", "Ration Card Number");
        LABELS.put("passbookNumber", "Passbook Number");
        LABELS.put("khazaneRecipientId", "Khajane Recipient ID");
        LABELS.put("tscMasterId", "TSC");
        LABELS.put("isOtherStateFarmer", "Other State Farmer");
        LABELS.put("email", "Email");
        LABELS.put("rdNumber", "RD Number");
        LABELS.put("casteStatus", "Caste Status");
        LABELS.put("genderStatus", "Gender Status");
        LABELS.put("registrationSource", "Registration Source");
        LABELS.put("active", "Active");
    }

    private static final Map<String, String> GENDERS = Map.of("1", "Male", "2", "Female", "3", "Third Gender");

    private static final Map<String, String> NAME_QUERIES = Map.of(
            "casteId", "select c.title from Caste c where c.casteId = :id",
            "farmerTypeId", "select f.farmerTypeName from FarmerType f where f.farmerTypeId = :id",
            "landCategoryId", "select l.landCategoryName from LandCategory l where l.landCategoryId = :id",
            "tscMasterId", "select t.name from TscMaster t where t.tscMasterId = :id");

    @Autowired
    JdbcTemplate jdbcTemplate;

    @PersistenceContext
    EntityManager entityManager;

    /** Comma-separated role IDs allowed to view farmer history; empty = any logged-in user. */
    @Value("${farmer.details-history.allowed-role-ids:}")
    private String allowedRoleIds;

    public boolean canViewHistory() {
        return AuditAccessHelper.isAllowed(allowedRoleIds);
    }

    /** Changes for one farmer grouped by save, newest first. */
    public List<FarmerHistoryResponse> getHistoryByFarmerId(Long farmerId) {
        Map<String, FarmerHistoryResponse> batches = new LinkedHashMap<>();
        Map<String, String> nameCache = new HashMap<>();

        jdbcTemplate.query(
                "SELECT change_batch_id, change_type, field_name, old_value, new_value, changed_by, changed_on, source " +
                        "FROM farmer_audit WHERE farmer_id = ? ORDER BY changed_on DESC, farmer_audit_id ASC",
                rs -> {
                    String batchId = rs.getString("change_batch_id");
                    FarmerHistoryResponse entry = batches.get(batchId);
                    if (entry == null) {
                        entry = FarmerHistoryResponse.builder()
                                .changeBatchId(batchId)
                                .changeType(rs.getString("change_type"))
                                .changedOn(rs.getTimestamp("changed_on"))
                                .changedBy(rs.getString("changed_by"))
                                .source(rs.getString("source"))
                                .changes(new ArrayList<>())
                                .build();
                        batches.put(batchId, entry);
                    }
                    String field = rs.getString("field_name");
                    entry.getChanges().add(FarmerHistoryResponse.FieldChange.builder()
                            .field(field)
                            .label(LABELS.getOrDefault(field, field))
                            .oldValue(displayValue(field, rs.getString("old_value"), nameCache))
                            .newValue(displayValue(field, rs.getString("new_value"), nameCache))
                            .build());
                },
                farmerId);

        return new ArrayList<>(batches.values());
    }

    /** Turns stored IDs into names (caste, farmer type, land category, TSC, gender); other values pass through. */
    private String displayValue(String field, String value, Map<String, String> cache) {
        if (value == null) {
            return null;
        }
        if ("genderId".equals(field)) {
            return GENDERS.getOrDefault(value, value);
        }
        String query = NAME_QUERIES.get(field);
        if (query == null) {
            return value;
        }
        return cache.computeIfAbsent(field + ":" + value, k -> lookupName(query, value));
    }

    private String lookupName(String query, String id) {
        try {
            List<?> result = entityManager.createQuery(query)
                    .setParameter("id", Long.valueOf(id))
                    .setMaxResults(1)
                    .getResultList();
            return result.isEmpty() || result.get(0) == null ? id : result.get(0).toString();
        } catch (Exception e) {
            log.warn("Could not resolve name for id {}: {}", id, e.getMessage());
            return id;
        }
    }
}
