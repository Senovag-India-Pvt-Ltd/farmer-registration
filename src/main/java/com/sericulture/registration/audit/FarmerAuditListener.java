package com.sericulture.registration.audit;

import com.sericulture.registration.model.entity.Farmer;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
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
 * Records field-level changes to Farmer rows in FARMER_AUDIT (XC-007 / SR-004).
 * <p>
 * Hooks Hibernate's post-insert and post-update events, so every code path that saves a Farmer through JPA
 * is covered without changing the services. A new farmer gets one REGISTERED entry holding the values it was
 * created with (for Seva Sindhu farmers these are the original FRUITS values); later saves get UPDATED entries
 * holding only the fields that changed. Rows are inserted just before the transaction commits, in the same
 * transaction, so a rolled-back farmer update leaves no history row.
 */
@Component
@Slf4j
public class FarmerAuditListener implements PostInsertEventListener, PostUpdateEventListener {

    public static final String TYPE_REGISTERED = "REGISTERED";
    public static final String TYPE_UPDATED = "UPDATED";

    /** Tracked Farmer properties. Labels for display live in FarmerHistoryService. */
    public static final List<String> TRACKED_FIELDS = List.of(
            "fruitsId", "firstName", "middleName", "lastName", "nameKan", "fatherName", "fatherNameKan",
            "dob", "genderId", "casteId", "differentlyAbled", "minority", "farmerTypeId", "landCategoryId",
            "totalLandHolding", "mobileNumber", "aadhaarNumber", "epicNumber", "rationCardNumber",
            "passbookNumber", "khazaneRecipientId", "tscMasterId", "isOtherStateFarmer", "email", "rdNumber",
            "casteStatus", "genderStatus", "registrationSource", "active");

    private static final String INSERT_SQL =
            "INSERT INTO farmer_audit (farmer_id, change_batch_id, change_type, field_name, old_value, new_value, changed_by, changed_on, source) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final EntityManagerFactory entityManagerFactory;

    public FarmerAuditListener(EntityManagerFactory entityManagerFactory) {
        this.entityManagerFactory = entityManagerFactory;
    }

    @PostConstruct
    void register() {
        entityManagerFactory.unwrap(SessionFactoryImplementor.class)
                .getServiceRegistry()
                .getService(EventListenerRegistry.class)
                .appendListeners(EventType.POST_UPDATE, this);
        entityManagerFactory.unwrap(SessionFactoryImplementor.class)
                .getServiceRegistry()
                .getService(EventListenerRegistry.class)
                .appendListeners(EventType.POST_INSERT, this);
        log.info("FarmerAuditListener registered for Farmer change history");
    }

    @Override
    public void onPostInsert(PostInsertEvent event) {
        if (!(event.getEntity() instanceof Farmer)) {
            return;
        }
        Object[] state = event.getState();
        Map<String, Integer> index = AuditSupport.indexOf(event.getPersister().getPropertyNames());
        Long farmerId = ((Number) event.getId()).longValue();
        String changedBy = AuditSupport.changedBy(index, state, "createdBy");
        String source = AuditSupport.currentRequestUri();
        String batchId = UUID.randomUUID().toString();
        Timestamp changedOn = new Timestamp(System.currentTimeMillis());

        List<Object[]> rows = new ArrayList<>();
        for (String field : TRACKED_FIELDS) {
            if (!index.containsKey(field)) {
                continue;
            }
            String value = display(field, AuditSupport.valueOf(index, state, field));
            if (value != null) {
                rows.add(new Object[]{farmerId, batchId, TYPE_REGISTERED, field, null, value, changedBy, changedOn, source});
            }
        }
        AuditSupport.insertBeforeCommit(event.getSession(), INSERT_SQL, rows, "farmer " + farmerId);
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        if (!(event.getEntity() instanceof Farmer)) {
            return;
        }
        Object[] oldState = event.getOldState();
        Object[] newState = event.getState();
        if (oldState == null || newState == null) {
            log.warn("Farmer {} updated without previous state; change history not recorded", event.getId());
            return;
        }

        Map<String, Integer> index = AuditSupport.indexOf(event.getPersister().getPropertyNames());
        Long farmerId = ((Number) event.getId()).longValue();
        String changedBy = AuditSupport.changedBy(index, newState, "modifiedBy");
        String source = AuditSupport.currentRequestUri();
        String batchId = UUID.randomUUID().toString();
        Timestamp changedOn = new Timestamp(System.currentTimeMillis());

        List<Object[]> rows = new ArrayList<>();
        for (String field : TRACKED_FIELDS) {
            if (!index.containsKey(field)) {
                continue;
            }
            String before = display(field, AuditSupport.valueOf(index, oldState, field));
            String after = display(field, AuditSupport.valueOf(index, newState, field));
            if (!Objects.equals(before, after)) {
                rows.add(new Object[]{farmerId, batchId, TYPE_UPDATED, field, before, after, changedBy, changedOn, source});
            }
        }
        AuditSupport.insertBeforeCommit(event.getSession(), INSERT_SQL, rows, "farmer " + farmerId);
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }

    private static String display(String field, Object value) {
        String text = AuditSupport.format(value);
        return text != null && "aadhaarNumber".equals(field) ? maskAadhaar(text) : text;
    }

    /** Aadhaar is never stored in full in the history table: keep only the last 4 characters. */
    private static String maskAadhaar(String aadhaar) {
        return aadhaar.length() <= 4 ? "XXXX" : "XXXXXXXX" + aadhaar.substring(aadhaar.length() - 4);
    }
}
