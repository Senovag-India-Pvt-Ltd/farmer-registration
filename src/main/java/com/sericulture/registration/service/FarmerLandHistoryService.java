package com.sericulture.registration.service;

import com.sericulture.registration.helper.AuditAccessHelper;
import com.sericulture.registration.model.api.farmerLandDetails.FarmerLandHistoryResponse;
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
import java.util.Set;

/** Read-only farmer land details history (rows written by FarmerLandAuditListener). */
@Service
@Slf4j
public class FarmerLandHistoryService {

    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put("surveyNumber", "Survey Number");
        LABELS.put("hissa", "Hissa");
        LABELS.put("categoryNumber", "Category Number");
        LABELS.put("ownerName", "Owner Name");
        LABELS.put("ownerNo", "Owner No.");
        LABELS.put("mainOwnerNo", "Main Owner No.");
        LABELS.put("surNoc", "Sur/Noc");
        LABELS.put("acre", "Acre");
        LABELS.put("gunta", "Gunta");
        LABELS.put("fGunta", "F-Gunta");
        LABELS.put("landOwnershipId", "Land Ownership");
        LABELS.put("soilTypeId", "Soil Type");
        LABELS.put("mulberrySourceId", "Mulberry Source");
        LABELS.put("mulberryArea", "Mulberry Area");
        LABELS.put("mulberryVarietyId", "Mulberry Variety");
        LABELS.put("plantationDate", "Plantation Date");
        LABELS.put("spacing", "Spacing");
        LABELS.put("plantationTypeId", "Plantation Type");
        LABELS.put("irrigationSourceId", "Irrigation Source");
        LABELS.put("irrigationTypeId", "Irrigation Type");
        LABELS.put("rearingHouseDetails", "Rearing House Details");
        LABELS.put("roofTypeId", "Roof Type");
        LABELS.put("silkWormVarietyId", "Silkworm Variety");
        LABELS.put("rearingCapacityCrops", "Rearing Capacity (Crops)");
        LABELS.put("rearingCapacityDlf", "Rearing Capacity (DFLs)");
        LABELS.put("subsidyAvailed", "Subsidy Availed");
        LABELS.put("subsidyId", "Subsidy");
        LABELS.put("loanDetails", "Loan Details");
        LABELS.put("equipmentDetails", "Equipment Details");
        LABELS.put("gpsLat", "GPS Latitude");
        LABELS.put("gpsLng", "GPS Longitude");
        LABELS.put("districtId", "District");
        LABELS.put("talukId", "Taluk");
        LABELS.put("hobliId", "Hobli");
        LABELS.put("villageId", "Village");
        LABELS.put("address", "Address");
        LABELS.put("pincode", "Pincode");
        LABELS.put("active", "Active");
    }

    /**
     * ID fields resolved to names. Every master entity here follows the same pattern:
     * entity X has id property xId and name property xName (e.g. District.districtId / District.districtName).
     */
    private static final Map<String, String> LOOKUP_ENTITIES = Map.ofEntries(
            Map.entry("landOwnershipId", "LandOwnership"),
            Map.entry("soilTypeId", "SoilType"),
            Map.entry("mulberrySourceId", "MulberrySource"),
            Map.entry("mulberryVarietyId", "MulberryVariety"),
            Map.entry("plantationTypeId", "PlantationType"),
            Map.entry("irrigationSourceId", "IrrigationSource"),
            Map.entry("irrigationTypeId", "IrrigationType"),
            Map.entry("roofTypeId", "RoofType"),
            Map.entry("silkWormVarietyId", "SilkWormVariety"),
            Map.entry("subsidyId", "Subsidy"),
            Map.entry("districtId", "District"),
            Map.entry("talukId", "Taluk"),
            Map.entry("hobliId", "Hobli"),
            Map.entry("villageId", "Village"));

    private static final Set<String> LABEL_FIELDS = Set.of("surveyNumber", "hissa");

    @Autowired
    JdbcTemplate jdbcTemplate;

    @PersistenceContext
    EntityManager entityManager;

    /** Comma-separated role IDs allowed to view land history; empty = any logged-in user. */
    @Value("${farmer.land-history.allowed-role-ids:}")
    private String allowedRoleIds;

    public boolean canViewHistory() {
        return AuditAccessHelper.isAllowed(allowedRoleIds);
    }

    /** Land history for a farmer, grouped by save, newest first. */
    public List<FarmerLandHistoryResponse> getHistoryByFarmerId(Long farmerId) {
        Map<String, FarmerLandHistoryResponse> batches = new LinkedHashMap<>();
        Map<String, String> nameCache = new HashMap<>();

        jdbcTemplate.query(
                "SELECT change_batch_id, farmer_land_details_id, change_type, field_name, old_value, new_value, " +
                        "changed_by, changed_on, source FROM farmer_land_audit WHERE farmer_id = ? " +
                        "ORDER BY changed_on DESC, farmer_land_audit_id ASC",
                rs -> {
                    String batchId = rs.getString("change_batch_id");
                    FarmerLandHistoryResponse entry = batches.get(batchId);
                    if (entry == null) {
                        entry = FarmerLandHistoryResponse.builder()
                                .changeBatchId(batchId)
                                .farmerLandDetailsId(rs.getLong("farmer_land_details_id"))
                                .changeType(rs.getString("change_type"))
                                .changedOn(rs.getTimestamp("changed_on"))
                                .changedBy(rs.getString("changed_by"))
                                .source(rs.getString("source"))
                                .changes(new ArrayList<>())
                                .build();
                        batches.put(batchId, entry);
                    }
                    String field = rs.getString("field_name");
                    entry.getChanges().add(FarmerLandHistoryResponse.FieldChange.builder()
                            .field(field)
                            .label(LABELS.getOrDefault(field, field))
                            .oldValue(displayValue(field, rs.getString("old_value"), nameCache))
                            .newValue(displayValue(field, rs.getString("new_value"), nameCache))
                            .build());
                },
                farmerId);

        List<FarmerLandHistoryResponse> result = new ArrayList<>(batches.values());
        addLandLabels(result);
        return result;
    }

    /** Survey number / hissa of each parcel as it is now (including deactivated parcels). */
    private void addLandLabels(List<FarmerLandHistoryResponse> entries) {
        List<Long> ids = entries.stream().map(FarmerLandHistoryResponse::getFarmerLandDetailsId).distinct().toList();
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, String> labels = new HashMap<>();
        try {
            List<Object[]> rows = entityManager.createQuery(
                            "select l.farmerLandDetailsId, l.surveyNumber, l.hissa from FarmerLandDetails l " +
                                    "where l.farmerLandDetailsId in :ids", Object[].class)
                    .setParameter("ids", ids)
                    .getResultList();
            for (Object[] row : rows) {
                labels.put(((Number) row[0]).longValue(), landLabel((String) row[1], (String) row[2]));
            }
        } catch (Exception e) {
            log.warn("Could not load land labels: {}", e.getMessage());
        }
        for (FarmerLandHistoryResponse entry : entries) {
            String label = labels.get(entry.getFarmerLandDetailsId());
            if (label == null) {
                // Parcel row no longer readable: fall back to the survey number / hissa recorded in history.
                String survey = null;
                String hissa = null;
                for (FarmerLandHistoryResponse.FieldChange c : entry.getChanges()) {
                    if (LABEL_FIELDS.contains(c.getField())) {
                        String v = c.getNewValue() != null ? c.getNewValue() : c.getOldValue();
                        if ("surveyNumber".equals(c.getField())) survey = v;
                        else hissa = v;
                    }
                }
                label = landLabel(survey, hissa);
            }
            entry.setLandLabel(label);
        }
    }

    private static String landLabel(String surveyNumber, String hissa) {
        boolean hasSurvey = surveyNumber != null && !surveyNumber.isBlank();
        boolean hasHissa = hissa != null && !hissa.isBlank();
        if (!hasSurvey && !hasHissa) {
            return null;
        }
        return "Sy. No. " + (hasSurvey ? surveyNumber.trim() : "-") + (hasHissa ? " / " + hissa.trim() : "");
    }

    /** Turns stored master IDs into names; other values pass through. */
    private String displayValue(String field, String value, Map<String, String> cache) {
        if (value == null) {
            return null;
        }
        String entity = LOOKUP_ENTITIES.get(field);
        if (entity == null) {
            return value;
        }
        return cache.computeIfAbsent(field + ":" + value, k -> lookupName(entity, value));
    }

    private String lookupName(String entity, String id) {
        String prefix = Character.toLowerCase(entity.charAt(0)) + entity.substring(1);
        String jpql = "select e." + prefix + "Name from " + entity + " e where e." + prefix + "Id = :id";
        try {
            List<?> result = entityManager.createQuery(jpql)
                    .setParameter("id", Long.valueOf(id))
                    .setMaxResults(1)
                    .getResultList();
            return result.isEmpty() || result.get(0) == null ? id : result.get(0).toString();
        } catch (Exception e) {
            log.warn("Could not resolve {} name for id {}: {}", entity, id, e.getMessage());
            return id;
        }
    }
}
