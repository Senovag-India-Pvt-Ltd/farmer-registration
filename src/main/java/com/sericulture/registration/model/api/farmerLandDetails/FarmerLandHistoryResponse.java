package com.sericulture.registration.model.api.farmerLandDetails;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** One save of one land parcel: what kind of change, who, when, through which API, and the fields involved. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FarmerLandHistoryResponse {

    private String changeBatchId;
    private Long farmerLandDetailsId;

    /** Survey number / hissa of the parcel as it is now, so users can tell parcels apart. */
    private String landLabel;

    /** ADDED, UPDATED or REMOVED. */
    private String changeType;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "dd-MM-yyyy HH:mm:ss", timezone = "Asia/Kolkata")
    private Date changedOn;

    private String changedBy;

    /** API path that made the change, e.g. /farmer-registration/v1/farmer-land-details/edit. */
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
