package com.sericulture.registration.repository;

import com.sericulture.registration.model.entity.TraderLicenseMigrationImport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** SR-016: import runs of the legacy trader register. */
@Repository
public interface TraderLicenseMigrationImportRepository extends JpaRepository<TraderLicenseMigrationImport, Long> {
    List<TraderLicenseMigrationImport> findTop50ByActiveOrderByTraderLicenseMigrationImportIdDesc(Boolean active);
}
