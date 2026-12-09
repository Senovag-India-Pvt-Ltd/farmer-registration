package com.sericulture.registration.service;

import com.sericulture.registration.helper.AuditAccessHelper;
import com.sericulture.registration.model.api.farmerBankAccount.FarmerBankAccountHistoryResponse;
import com.sericulture.registration.model.entity.FarmerBankAccountAudit;
import com.sericulture.registration.repository.FarmerBankAccountAuditRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Read-only view of farmer bank account changes (XC-007 audit history).
 * Rows are written by FarmerBankAccountService on every add/edit; this service never modifies them.
 */
@Service
@Slf4j
public class FarmerBankAccountHistoryService {

    @Autowired
    FarmerBankAccountAuditRepository farmerBankAccountAuditRepository;

    /**
     * Comma-separated role IDs allowed to view bank account history.
     * Empty = any logged-in user (set this in each environment to restrict access).
     */
    @Value("${farmer.bank-history.allowed-role-ids:}")
    private String allowedRoleIds;

    /** True when the logged-in user's role may view bank account history. */
    public boolean canViewHistory() {
        return AuditAccessHelper.isAllowed(allowedRoleIds);
    }

    /** History for a farmer, newest first. */
    public List<FarmerBankAccountHistoryResponse> getHistoryByFarmerId(Long farmerId) {
        List<Object[]> rows = farmerBankAccountAuditRepository.findHistoryByFarmerId(farmerId);
        List<FarmerBankAccountHistoryResponse> result = new ArrayList<>();
        Map<Long, FarmerBankAccountAudit> previousByAccount = new HashMap<>();

        for (Object[] row : rows) {
            FarmerBankAccountAudit audit = (FarmerBankAccountAudit) row[0];
            String changedBy = (String) row[1];
            Date changedOn = (Date) row[2];

            FarmerBankAccountAudit previous = previousByAccount.get(audit.getFarmerBankAccountId());
            List<String> changedFields = previous == null ? Collections.emptyList() : diff(previous, audit);

            result.add(FarmerBankAccountHistoryResponse.builder()
                    .farmerBankAccountAuditId(audit.getFarmerBankAccountAuditId())
                    .farmerBankAccountId(audit.getFarmerBankAccountId())
                    .farmerId(audit.getFarmerId())
                    .changeType(previous == null ? "ADDED" : "UPDATED")
                    .changedFields(changedFields)
                    .farmerBankName(audit.getFarmerBankName())
                    .farmerBankAccountNumber(audit.getFarmerBankAccountNumber())
                    .farmerBankBranchName(audit.getFarmerBankBranchName())
                    .farmerBankIfscCode(audit.getFarmerBankIfscCode())
                    .reasonMasterId(audit.getReasonMasterId())
                    .remark(audit.getRemark())
                    .changedBy(changedBy)
                    .changedOn(changedOn)
                    .build());

            previousByAccount.put(audit.getFarmerBankAccountId(), audit);
        }

        Collections.reverse(result);
        return result;
    }

    private List<String> diff(FarmerBankAccountAudit before, FarmerBankAccountAudit after) {
        List<String> changed = new ArrayList<>();
        if (!same(before.getFarmerBankName(), after.getFarmerBankName())) changed.add("Bank Name");
        if (!same(before.getFarmerBankBranchName(), after.getFarmerBankBranchName())) changed.add("Branch Name");
        if (!same(before.getFarmerBankIfscCode(), after.getFarmerBankIfscCode())) changed.add("IFSC Code");
        if (!same(before.getFarmerBankAccountNumber(), after.getFarmerBankAccountNumber())) changed.add("Account Number");
        return changed;
    }

    private boolean same(String a, String b) {
        return Objects.equals(a == null ? null : a.trim(), b == null ? null : b.trim());
    }
}
