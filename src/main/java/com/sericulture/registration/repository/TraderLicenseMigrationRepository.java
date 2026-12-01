package com.sericulture.registration.repository;

import com.sericulture.registration.model.entity.TraderLicenseMigration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** SR-016: legacy trader licence migration rows + the lookups the import / verify / duplicate guard need. */
@Repository
public interface TraderLicenseMigrationRepository extends JpaRepository<TraderLicenseMigration, Long> {

    List<TraderLicenseMigration> findByLicenceKeyIn(Collection<String> keys);

    Optional<TraderLicenseMigration> findFirstByLicenceKey(String key);

    /** Normalised licence number: upper case, without spaces / tabs / non-breaking spaces. */
    String KEY_SQL = "upper(replace(replace(replace(t.trader_license_number, ' ', ''), char(9), ''), char(160), ''))";

    /**
     * Active trader_license rows with this normalised licence number. 0 trader_license_id, 1 arn_number,
     * 2 trader_license_number, 3 first_name, 4 middle_name, 5 last_name, 6 mobile_number, 7 trader_type_id,
     * 8 trader type name, 9 market name, 10 application_date, 11 created_by, 12 created_date
     */
    @Query(nativeQuery = true, value = "select t.trader_license_id, t.arn_number, t.trader_license_number, t.first_name, "
            + "t.middle_name, t.last_name, t.mobile_number, t.trader_type_id, tt.trader_type_name, m.market_name, "
            + "t.application_date, t.created_by, t.created_date "
            + "from trader_license t "
            + "left join trader_type_master tt on tt.trader_type_id = t.trader_type_id "
            + "left join market_master m on m.market_master_id = t.market_master_id "
            + "where t.active = 1 and " + KEY_SQL + " in (:keys) order by t.trader_license_id")
    List<Object[]> activeTradersByKeys(@Param("keys") Collection<String> keys);

    /** Licence numbers held by more than one separate licence (different ARN). 0 key, 1 records, 2 distinct ARNs. */
    @Query(nativeQuery = true, value = "select " + KEY_SQL + " k, count(*) n, count(distinct isnull(t.arn_number, "
            + "cast(t.trader_license_id as varchar(30)))) arns from trader_license t "
            + "where t.active = 1 and t.trader_license_number is not null and ltrim(rtrim(t.trader_license_number)) <> '' "
            + "group by " + KEY_SQL + " having count(distinct isnull(t.arn_number, cast(t.trader_license_id as varchar(30)))) > 1 "
            + "order by k")
    List<Object[]> duplicateKeys();

    /** 0 trader_type_id, 1 trader_type_name. */
    @Query(nativeQuery = true, value = "select trader_type_id, trader_type_name from trader_type_master where active = 1")
    List<Object[]> traderTypes();

    /** 0 DISTRICT_ID, 1 DISTRICT_NAME, 2 STATE_ID. */
    @Query(nativeQuery = true, value = "select DISTRICT_ID, DISTRICT_NAME, STATE_ID from district where ACTIVE = 1")
    List<Object[]> districts();

    /** 0 market_master_id, 1 market_name. */
    @Query(nativeQuery = true, value = "select market_master_id, market_name from market_master where active = 1")
    List<Object[]> markets();
}
