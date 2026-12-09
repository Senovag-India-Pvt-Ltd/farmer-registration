package com.sericulture.registration.repository;

import com.sericulture.registration.model.entity.FarmerBankAccount;
import com.sericulture.registration.model.entity.FarmerBankAccountAudit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.PagingAndSortingRepository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FarmerBankAccountAuditRepository extends PagingAndSortingRepository<FarmerBankAccountAudit, Long> {

    public FarmerBankAccountAudit save(FarmerBankAccountAudit farmerBankAccountAudit);

    /**
     * Bank account history for one farmer, oldest first.
     * Each row is [FarmerBankAccountAudit, createdBy (String), createdDate (java.util.Date)].
     * createdBy/createdDate live on BaseEntity, which has no getters, so they are selected explicitly.
     */
    @Query("select a, a.createdBy, a.createdDate from FarmerBankAccountAudit a " +
            "where a.farmerId = :farmerId order by a.farmerBankAccountAuditId asc")
    List<Object[]> findHistoryByFarmerId(@Param("farmerId") Long farmerId);
}
