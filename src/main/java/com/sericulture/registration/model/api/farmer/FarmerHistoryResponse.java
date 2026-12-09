package com.sericulture.registration.model.api.farmer;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** One save of a farmer record: who, when, through which API, and the fields that changed. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FarmerHistoryResponse {

    private String changeBatchId;

    /** REGISTERED (values the farmer was created with, e.g. original FRUITS values) or UPDATED. */
    private String changeType;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "dd-MM-yyyy HH:mm:ss", timezone = "Asia/Kolkata")
    private Date changedOn;

    private String changedBy;

    /** API path that made the change, e.g. /farmer-registration/v1/farmer/edit. */
    private String source;

    @Builder.Default
    private List<FieldChange> changes = new ArrayList<>();

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FieldChange {
        private String field;
        private String label;
        private String oldValue;
        private String newValue;
    }
}
