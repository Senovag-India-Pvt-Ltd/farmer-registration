package com.sericulture.registration.controller;

import com.sericulture.registration.model.ResponseWrapper;
import com.sericulture.registration.model.api.farmerLandDetails.FarmerLandHistoryResponse;
import com.sericulture.registration.service.FarmerLandHistoryService;
import com.sericulture.registration.service.HistoryJurisdictionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Read-only farmer land details change history (XC-007 / SR-004). There are deliberately no write endpoints. */
@RestController
@RequestMapping("/v1/farmer-land-history")
public class FarmerLandHistoryController {

    @Autowired
    FarmerLandHistoryService farmerLandHistoryService;

    @Autowired
    HistoryJurisdictionService historyJurisdictionService;

    @Operation(summary = "Farmer land details change history",
            description = "Land parcels added, edited or removed for the farmer: who, when, through which API, old and new values. Newest first.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Ok Response"),
            @ApiResponse(responseCode = "403", description = "Forbidden - the user's role is not allowed to view land history")
    })
    @GetMapping("/{farmerId}")
    public ResponseEntity<?> getHistory(@PathVariable final Long farmerId) {
        ResponseWrapper rw = ResponseWrapper.createWrapper(List.class);
        if (!farmerLandHistoryService.canViewHistory() || !historyJurisdictionService.canViewFarmer(farmerId)) {
            rw.setErrorCode(HttpStatus.FORBIDDEN.value());
            rw.setErrorMessages(List.of("You are not authorised to view land details change history."));
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(rw);
        }
        List<FarmerLandHistoryResponse> history = farmerLandHistoryService.getHistoryByFarmerId(farmerId);
        rw.setContent(history);
        rw.setTotalRecords((long) history.size());
        return ResponseEntity.ok(rw);
    }
}
