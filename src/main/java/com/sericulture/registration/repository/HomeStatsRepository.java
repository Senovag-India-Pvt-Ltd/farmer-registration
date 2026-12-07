package com.sericulture.registration.repository;

import com.sericulture.registration.model.entity.Farmer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * Home-page statistics — single round-trip count query for the public landing page.
 *
 * Returns one row of pre-aggregated counts so the FE doesn't have to fetch full
 * farmer/reeler/etc. tables just to call `.length`. Each scalar lives behind its
 * own subquery, so a slow / missing table never sinks the whole panel.
 */
@Repository
public interface HomeStatsRepository extends JpaRepository<Farmer, Long> {

    @Query(nativeQuery = true, value = """
        SELECT
            -- Registered farmers = active farmers WITH a Fruits ID (no Fruits ID = not counted anywhere).
            (SELECT COUNT(*) FROM farmer WHERE active = 1
                AND NULLIF(LTRIM(RTRIM(fruits_id)), '') IS NOT NULL)                        AS farmers,
            (SELECT COUNT(*) FROM reeler WHERE active = 1)                                 AS reelers,
            (SELECT COUNT(*) FROM trader_license WHERE active = 1)                         AS traders,
            (SELECT COUNT(*)
               FROM external_unit_registration eur
               INNER JOIN external_unit_type_master eut
                       ON eur.external_unit_type_id = eut.external_unit_type_id
              WHERE eur.active = 1
                AND UPPER(LTRIM(RTRIM(eut.external_unit_type_name))) = 'RSP')             AS rsp,
            (SELECT COUNT(*)
               FROM external_unit_registration eur
               INNER JOIN external_unit_type_master eut
                       ON eur.external_unit_type_id = eut.external_unit_type_id
              WHERE eur.active = 1
                AND UPPER(LTRIM(RTRIM(eut.external_unit_type_name))) = 'NSSO')            AS nsso,
            (SELECT COUNT(*)
               FROM external_unit_registration eur
               INNER JOIN external_unit_type_master eut
                       ON eur.external_unit_type_id = eut.external_unit_type_id
              WHERE eur.active = 1
                AND UPPER(LTRIM(RTRIM(eut.external_unit_type_name))) = 'RCRC')            AS crc,
            -- Beneficiaries = applications actually PAID through DBT, read from the DBT payment records
            -- (sc_application_transaction = PAYMENT SUCCESS IN DBT), the same source as the Power BI DBT
            -- feed. The form status alone is not used: paid forms can still read DBT PUSHED, and
            -- ACKNOWLEDGEMENT SUCCESS only means DBT accepted the file. Deleted applications excluded.
            (SELECT COUNT(DISTINCT t.application_form_id)
               FROM sc_application_transaction t
               JOIN sc_application_form af ON af.sc_application_form_id = t.application_form_id AND af.active = 1
              WHERE t.active = 1
                AND t.application_status = 'PAYMENT SUCCESS IN DBT'
            )                                                                              AS beneficiaries,
            -- Amount disbursed = amount actually paid in those DBT payment records.
            (SELECT COALESCE(SUM(CAST(t.sanction_amount AS DECIMAL(18,2))), 0)
               FROM sc_application_transaction t
               JOIN sc_application_form af ON af.sc_application_form_id = t.application_form_id AND af.active = 1
              WHERE t.active = 1
                AND t.application_status = 'PAYMENT SUCCESS IN DBT'
            )                                                                              AS disbursed_amount,
            -- Master-data counts are colocated in the same database, so we can fetch
            -- everything in one round-trip instead of a second cross-service call.
            -- Government farms / grainages: test and dummy master rows (name containing "test", or "NA")
            -- stay active for testing but are not counted.
            (SELECT COUNT(*) FROM farm_master
              WHERE active = 1 AND farm_name NOT LIKE '%test%'
                AND UPPER(LTRIM(RTRIM(ISNULL(farm_name, '')))) NOT IN ('', 'NA', 'N/A'))        AS farms,
            (SELECT COUNT(*) FROM grainage_master
              WHERE active = 1 AND grainage_master_name NOT LIKE '%test%'
                AND UPPER(LTRIM(RTRIM(ISNULL(grainage_master_name, '')))) NOT IN ('', 'NA', 'N/A')) AS grainages,
            (SELECT COUNT(*) FROM market_master     WHERE active = 1)                      AS markets,
            (SELECT COUNT(*) FROM sc_sub_scheme_details WHERE active = 1)                      AS schemes
    """)
    List<Map<String, Object>> getHomeStatsCounts();

    // Farmer count strip on the farmer list pages: one pass over farmer, no other tables.
    // farmers = active farmers WITH a Fruits ID (the only farmer count shown anywhere);
    // the without-Fruits / other-state figures are kept for API callers but not shown.
    @Query(nativeQuery = true, value = """
        SELECT
            SUM(CASE WHEN NULLIF(LTRIM(RTRIM(fruits_id)), '') IS NOT NULL THEN 1 ELSE 0 END) AS farmers,
            SUM(CASE WHEN NULLIF(LTRIM(RTRIM(fruits_id)), '') IS NOT NULL THEN 1 ELSE 0 END) AS farmers_with_fruits,
            SUM(CASE WHEN ISNULL(is_other_state_farmer, 0) = 0 AND NULLIF(LTRIM(RTRIM(fruits_id)), '') IS NULL THEN 1 ELSE 0 END) AS farmers_without_fruits,
            SUM(CASE WHEN ISNULL(is_other_state_farmer, 0) = 1 THEN 1 ELSE 0 END) AS farmers_other_state
        FROM farmer
        WHERE active = 1
    """)
    List<Map<String, Object>> getFarmerCounts();
}
