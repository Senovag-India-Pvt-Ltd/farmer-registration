package com.sericulture.registration.service;

import com.sericulture.registration.helper.Util;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * Optional territorial check for the farmer / land / bank history APIs (XC-007 "appropriately restricted").
 * <p>
 * When {@code farmer.history.restrict-to-jurisdiction=true}, the logged-in user only sees history of farmers in
 * their own area, based on the user's UserMaster record and the farmer's TSC:
 * <ul>
 *   <li>user has a TSC -> only farmers of that TSC</li>
 *   <li>else user has a taluk -> only farmers whose TSC is in that taluk</li>
 *   <li>else user has a district -> only farmers whose TSC is in that district</li>
 *   <li>else (state / head office user) -> all farmers</li>
 * </ul>
 * A farmer without a TSC is visible to everyone allowed by role, because their area cannot be determined.
 */
@Service
@Slf4j
public class HistoryJurisdictionService {

    @PersistenceContext
    EntityManager entityManager;

    @Value("${farmer.history.restrict-to-jurisdiction:false}")
    private boolean restrictToJurisdiction;

    public boolean canViewFarmer(Long farmerId) {
        if (!restrictToJurisdiction) {
            return true;
        }
        try {
            Long userMasterId = Util.getTokenValues().getUserMasterId();
            if (userMasterId == null) {
                return false;
            }
            List<Object[]> users = entityManager.createQuery(
                            "select u.tscMasterId, u.talukId, u.districtId from UserMaster u where u.userMasterId = :id", Object[].class)
                    .setParameter("id", userMasterId)
                    .getResultList();
            if (users.isEmpty()) {
                return false;
            }
            Long userTsc = toLong(users.get(0)[0]);
            Long userTaluk = toLong(users.get(0)[1]);
            Long userDistrict = toLong(users.get(0)[2]);
            if (userTsc == null && userTaluk == null && userDistrict == null) {
                return true; // state / head office user
            }

            List<Object[]> farmers = entityManager.createQuery(
                            "select f.tscMasterId, t.talukId, t.districtId from Farmer f " +
                                    "left join TscMaster t on f.tscMasterId = t.tscMasterId where f.farmerId = :id", Object[].class)
                    .setParameter("id", farmerId)
                    .getResultList();
            if (farmers.isEmpty() || farmers.get(0)[0] == null) {
                return true; // area of the farmer is unknown
            }
            Long farmerTsc = toLong(farmers.get(0)[0]);
            Long farmerTaluk = toLong(farmers.get(0)[1]);
            Long farmerDistrict = toLong(farmers.get(0)[2]);

            if (userTsc != null) {
                return Objects.equals(userTsc, farmerTsc);
            }
            if (userTaluk != null) {
                return Objects.equals(userTaluk, farmerTaluk);
            }
            return Objects.equals(userDistrict, farmerDistrict);
        } catch (Exception e) {
            log.warn("Jurisdiction check failed for farmer {}: {}", farmerId, e.getMessage());
            return false;
        }
    }

    private static Long toLong(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }
}
