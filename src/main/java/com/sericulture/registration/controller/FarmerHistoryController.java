package com.sericulture.registration.controller;

import com.sericulture.registration.model.ResponseWrapper;
import com.sericulture.registration.model.api.farmer.FarmerHistoryResponse;
import com.sericulture.registration.service.FarmerHistoryService;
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

/** Read-only farmer details change history (XC-007 / SR-004). There are deliberately no write endpoints. */
@RestController
@RequestMapping("/v1/farmer-history")
public class FarmerHistoryController {

    @Autowired
    FarmerHistoryService farmerHistoryService;

    @Autowired
    HistoryJurisdictionService historyJurisdictionService;

    @Operation(summary = "Farmer details change history",
            description = "Every change to the farmer's identity/eligibility fields: who, when, through which API, old and new values. Newest first.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Ok Response"),
            @ApiResponse(responseCode = "403", description = "Forbidden - the user's role is not allowed to view farmer history")
    })
    @GetMapping("/{farmerId}")
    public ResponseEntity<?> getHistory(@PathVariable final Long farmerId) {
        ResponseWrapper rw = ResponseWrapper.createWrapper(List.class);
        if (!farmerHistoryService.canViewHistory() || !historyJurisdictionService.canViewFarmer(farmerId)) {
            rw.setErrorCode(HttpStatus.FORBIDDEN.value());
            rw.setErrorMessages(List.of("You are not authorised to view farmer change history."));
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(rw);
        }
        List<FarmerHistoryResponse> history = farmerHistoryService.getHistoryByFarmerId(farmerId);
        rw.setContent(history);
        rw.setTotalRecords((long) history.size());
        return ResponseEntity.ok(rw);
    }
}
