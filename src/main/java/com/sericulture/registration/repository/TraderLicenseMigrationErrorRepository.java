package com.sericulture.registration.repository;

import com.sericulture.registration.model.entity.TraderLicenseMigrationError;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** SR-016: rejected rows of a legacy trader register import. */
@Repository
public interface TraderLicenseMigrationErrorRepository extends JpaRepository<TraderLicenseMigrationError, Long> {
    List<TraderLicenseMigrationError> findTop1000ByImportIdOrderByRowNumberInFileAsc(Long importId);
}
