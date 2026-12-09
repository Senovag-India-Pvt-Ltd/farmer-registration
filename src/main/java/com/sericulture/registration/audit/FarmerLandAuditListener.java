package com.sericulture.registration.audit;

import com.sericulture.registration.model.entity.FarmerLandDetails;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventSource;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostInsertEventListener;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Records farmer land details history in FARMER_LAND_AUDIT (XC-007 / SR-004):
 * ADDED when a land parcel is created, UPDATED with each changed field, REMOVED when it is deactivated.
 * <p>
 * Hooks Hibernate's post-insert and post-update events, so every code path that saves land details through
 * JPA is covered. Rows are written in the same transaction, just before commit.
 */
@Component
@Slf4j
public class FarmerLandAuditListener implements PostInsertEventListener, PostUpdateEventListener {

    /** Tracked FarmerLandDetails properties. Labels for display live in FarmerLandHistoryService. */
    public static final List<String> TRACKED_FIELDS = List.of(
            "surveyNumber", "hissa", "categoryNumber", "ownerName", "ownerNo", "mainOwnerNo", "surNoc",
            "acre", "gunta", "fGunta", "landOwnershipId", "soilTypeId",
            "mulberrySourceId", "mulberryArea", "mulberryVarietyId", "plantationDate", "spacing", "plantationTypeId",
            "irrigationSourceId", "irrigationTypeId", "rearingHouseDetails", "roofTypeId", "silkWormVarietyId",
            "rearingCapacityCrops", "rearingCapacityDlf", "subsidyAvailed", "subsidyId", "loanDetails", "equipmentDetails",
            "gpsLat", "gpsLng", "districtId", "talukId", "hobliId", "villageId", "address", "pincode", "active");

    private static final String INSERT_SQL =
            "INSERT INTO farmer_land_audit (farmer_land_details_id, farmer_id, change_batch_id, change_type, field_name, " +
                    "old_value, new_value, changed_by, changed_on, source) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final EntityManagerFactory entityManagerFactory;

    public FarmerLandAuditListener(EntityManagerFactory entityManagerFactory) {
        this.entityManagerFactory = entityManagerFactory;
    }

    @PostConstruct
    void register() {
        EventListenerRegistry registry = entityManagerFactory.unwrap(SessionFactoryImplementor.class)
                .getServiceRegistry()
                .getService(EventListenerRegistry.class);
        registry.appendListeners(EventType.POST_INSERT, (PostInsertEventListener) this);
        registry.appendListeners(EventType.POST_UPDATE, (PostUpdateEventListener) this);
        log.info("FarmerLandAuditListener registered for land details change history");
    }

    /** New land parcel: record every tracked field that has a value. */
    @Override
    public void onPostInsert(PostInsertEvent event) {
        if (!(event.getEntity() instanceof FarmerLandDetails)) {
            return;
        }
        Object[] state = event.getState();
        Map<String, Integer> index = AuditSupport.indexOf(event.getPersister().getPropertyNames());
        List<String[]> changes = new ArrayList<>();
        for (String field : TRACKED_FIELDS) {
            if ("active".equals(field)) {
                continue;
            }
            String value = AuditSupport.format(AuditSupport.valueOf(index, state, field));
            if (value != null) {
                changes.add(new String[]{field, null, value});
            }
        }
        write(event.getSession(), event.getId(), index, state, "createdBy", "ADDED", changes);
    }

    /** Edit or deactivation: record each tracked field that changed. */
    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        if (!(event.getEntity() instanceof FarmerLandDetails)) {
            return;
        }
        Object[] oldState = event.getOldState();
        Object[] newState = event.getState();
        if (oldState == null || newState == null) {
            log.warn("Land details {} updated without previous state; change history not recorded", event.getId());
            return;
        }
        Map<String, Integer> index = AuditSupport.indexOf(event.getPersister().getPropertyNames());
        List<String[]> changes = new ArrayList<>();
        for (String field : TRACKED_FIELDS) {
            if (!index.containsKey(field)) {
                continue;
            }
            String before = AuditSupport.format(AuditSupport.valueOf(index, oldState, field));
            String after = AuditSupport.format(AuditSupport.valueOf(index, newState, field));
            if (!Objects.equals(before, after)) {
                changes.add(new String[]{field, before, after});
            }
        }
        Object wasActive = AuditSupport.valueOf(index, oldState, "active");
        Object isActive = AuditSupport.valueOf(index, newState, "active");
        boolean removed = !Boolean.FALSE.equals(wasActive) && Boolean.FALSE.equals(isActive);
        write(event.getSession(), event.getId(), index, newState, "modifiedBy", removed ? "REMOVED" : "UPDATED", changes);
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }

    private void write(EventSource session, Object id, Map<String, Integer> index, Object[] state,
                       String userProperty, String changeType, List<String[]> changes) {
        if (changes.isEmpty()) {
            return;
        }
        Long landDetailsId = ((Number) id).longValue();
        Object farmerIdValue = AuditSupport.valueOf(index, state, "farmerId");
        Long farmerId = farmerIdValue == null ? null : ((Number) farmerIdValue).longValue();
        String changedBy = AuditSupport.changedBy(index, state, userProperty);
        String source = AuditSupport.currentRequestUri();
        String batchId = UUID.randomUUID().toString();
        Timestamp changedOn = new Timestamp(System.currentTimeMillis());

        List<Object[]> rows = new ArrayList<>();
        for (String[] c : changes) {
            rows.add(new Object[]{landDetailsId, farmerId, batchId, changeType, c[0], c[1], c[2], changedBy, changedOn, source});
        }
        AuditSupport.insertBeforeCommit(session, INSERT_SQL, rows, "land details " + landDetailsId);
    }
}
