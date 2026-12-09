package com.sericulture.registration.model.api.farmerBankAccount;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Date;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FarmerBankAccountHistoryResponse {

    private Long farmerBankAccountAuditId;
    private Long farmerBankAccountId;
    private Long farmerId;

    /** ADDED for the first record of an account, UPDATED for later changes to the same account. */
    private String changeType;
    /** Field labels that differ from the previous version of the same account (empty for ADDED). */
    private List<String> changedFields;

    private String farmerBankName;
    private String farmerBankAccountNumber;
    private String farmerBankBranchName;
    private String farmerBankIfscCode;

    private Long reasonMasterId;
    private String remark;

    /** Login name of the user who made the change. */
    private String changedBy;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "dd-MM-yyyy HH:mm:ss", timezone = "Asia/Kolkata")
    private Date changedOn;
}
