package com.sericulture.registration.controller;

import com.sericulture.registration.model.ResponseWrapper;
import com.sericulture.registration.model.api.farmerBankAccount.EditFarmerBankAccountRequest;
import com.sericulture.registration.model.api.farmerBankAccount.FarmerBankAccountRequest;
import com.sericulture.registration.model.api.farmerBankAccount.FarmerBankAccountHistoryResponse;
import com.sericulture.registration.model.api.farmerBankAccount.FarmerBankAccountResponse;
import com.sericulture.registration.service.FarmerBankAccountHistoryService;
import com.sericulture.registration.service.FarmerBankAccountService;
import com.sericulture.registration.service.HistoryJurisdictionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/v1/farmer-bank-account")
public class FarmerBankAccountController {

    @Autowired
    FarmerBankAccountService farmerBankAccountService;

    @Autowired
    FarmerBankAccountHistoryService farmerBankAccountHistoryService;

    @Autowired
    HistoryJurisdictionService historyJurisdictionService;

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, Object> response = new HashMap<>();
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });
        response.put("validationErrors", errors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @Operation(summary = "Insert FarmerBankAccount Details", description = "Creates FarmerBankAccount Details in to DB")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Ok Response"),
            @ApiResponse(responseCode = "400", description = "Bad Request - Has validation errors",
                    content =
                            {
                                    @Content(mediaType = "application/json", schema =
                                    @Schema(example = "{\"errorType\":\"VALIDATION\",\"message\":[{\"message\":\"FarmerBankAccount name should be more than 1 characters.\",\"label\":\"name\",\"locale\":null}]}"))
                            }),
            @ApiResponse(responseCode = "500", description = "Internal Server Error - Error occurred while processing the request.")
    })
    @PostMapping("/add")
    public ResponseEntity<?> addFarmerBankAccountDetails(@Valid @RequestBody FarmerBankAccountRequest farmerBankAccountRequest){
        ResponseWrapper rw = ResponseWrapper.createWrapper(FarmerBankAccountResponse.class);

        rw.setContent(farmerBankAccountService.insertFarmerBankAccountDetails(farmerBankAccountRequest));
        return ResponseEntity.ok(rw);
    }

    @GetMapping("/list")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "No Content - inserted successfully",content =
                    {
                            @Content(mediaType = "application/json", schema =
                            @Schema(example = "{\"content\":{\"totalItems\":1,\"farmerBankAccount\":[{\"id\":1,\"farmerBankName\":\"SBI\",\"farmerAccountNumber\":\"12345\",\"farmerBankBranchName\":\"Bengaluru\",\"farmerBankIfscCode\":\"122SBI\"},{\"id\":2,\"farmerBankName\":\"SBI\",\"farmerAccountNumber\":\"12345\",\"farmerBankBranchName\":\"Bengaluru\",\"farmerBankIfscCode\":\"122SBI\"}],\"totalPages\":1,\"currentPage\":0},\"errorMessages\":[]}"))
                    }),
            @ApiResponse(responseCode = "400", description = "Bad Request - Has validation errors",
                    content =
                            {
                                    @Content(mediaType = "application/json", schema =
                                    @Schema(example = "{\"content\":null,\"errorMessages\":[{\"errorType\":\"VALIDATION\",\"message\":[{\"message\":\"Invalid Id\",\"label\":\"NON_LABEL_MESSAGE\",\"locale\":null}]}]}"))
                            }),
            @ApiResponse(responseCode = "500", description = "Internal Server Error - Error occurred while processing the request.")
    })
    public ResponseEntity<?> getPaginatedList(
            @RequestParam(defaultValue = "0") final Integer pageNumber,
            @RequestParam(defaultValue = "5") final Integer size
    ) {
        ResponseWrapper rw = ResponseWrapper.createWrapper(Map.class);
        rw.setContent(farmerBankAccountService.getPaginatedFarmerBankAccountDetails(PageRequest.of(pageNumber, size)));
        return ResponseEntity.ok(rw);
    }

    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "No Content - deleted successfully"),
            @ApiResponse(responseCode = "400", description = "Bad Request - Has validation errors",
                    content =
                            {
                                    @Content(mediaType = "application/json", schema =
                                    @Schema(example = "{\"content\":null,\"errorMessages\":[{\"errorType\":\"VALIDATION\",\"message\":[{\"message\":\"Invalid Id\",\"label\":\"NON_LABEL_MESSAGE\",\"locale\":null}]}]}"))
                            }),
            @ApiResponse(responseCode = "500", description = "Internal Server Error - Error occurred while processing the request.")
    })
    @DeleteMapping("/delete/{id}")
    public ResponseEntity<?> deleteFarmerBankAccountDetails(
            @PathVariable final Integer id
    ) {
        ResponseWrapper rw = ResponseWrapper.createWrapper(FarmerBankAccountResponse.class);

        rw.setContent(farmerBankAccountService.deleteFarmerBankAccountDetails(id));
        return ResponseEntity.ok(rw);
    }

    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Object saved details"),
            @ApiResponse(responseCode = "400", description = "Bad Request - Has validation errors",
                    content =
                            {
                                    @Content(mediaType = "application/json", schema =
                                    @Schema(example = "{\"content\":null,\"errorMessages\":[{\"errorType\":\"VALIDATION\",\"message\":[{\"message\":\"Invalid Id\",\"label\":\"NON_LABEL_MESSAGE\",\"locale\":null}]}]}"))
                            }),
            @ApiResponse(responseCode = "500", description = "Internal Server Error - Error occurred while processing the request.")
    })
    @PostMapping("/edit")
    public ResponseEntity<?> editFarmerBankAccountDetails(
            @Valid @RequestBody final EditFarmerBankAccountRequest editFarmerBankAccountRequest
    ) {
        ResponseWrapper<FarmerBankAccountResponse> rw = ResponseWrapper.createWrapper(FarmerBankAccountResponse.class);
        rw.setContent(farmerBankAccountService.updateFarmerBankAccountDetails(editFarmerBankAccountRequest));
        return ResponseEntity.ok(rw);
    }

    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Ok Response"),
            @ApiResponse(responseCode = "400", description = "Bad Request - Has validation errors",
                    content =
                            {
                                    @Content(mediaType = "application/json", schema =
                                    @Schema(example = "{\"content\":null,\"errorMessages\":[{\"errorType\":\"VALIDATION\",\"message\":[{\"message\":\"Invalid Id\",\"label\":\"NON_LABEL_MESSAGE\",\"locale\":null}]}]}"))
                            }),
            @ApiResponse(responseCode = "500", description = "Internal Server Error - Error occurred while processing the request.")
    })
    @GetMapping("/get/{id}")
    public ResponseEntity<?> getById(
            @PathVariable final Integer id
    ) {
        ResponseWrapper rw = ResponseWrapper.createWrapper(FarmerBankAccountResponse.class);

        rw.setContent(farmerBankAccountService.getById(id));
        return ResponseEntity.ok(rw);
    }

    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Ok Response"),
            @ApiResponse(responseCode = "400", description = "Bad Request - Has validation errors",
                    content =
                            {
                                    @Content(mediaType = "application/json", schema =
                                    @Schema(example = "{\"content\":null,\"errorMessages\":[{\"errorType\":\"VALIDATION\",\"message\":[{\"message\":\"Invalid Id\",\"label\":\"NON_LABEL_MESSAGE\",\"locale\":null}]}]}"))
                            }),
            @ApiResponse(responseCode = "500", description = "Internal Server Error - Error occurred while processing the request.")
    })
    @GetMapping("/get-by-farmer-id/{id}")
    public ResponseEntity<?> getByFarmerId(
            @PathVariable final Integer id
    ) {
        ResponseWrapper rw = ResponseWrapper.createWrapper(FarmerBankAccountResponse.class);

        rw.setContent(farmerBankAccountService.getByFarmerId(id));
        return ResponseEntity.ok(rw);
    }

    @Operation(summary = "Farmer bank account change history",
            description = "Read-only list of every add/edit of the farmer's bank account: who, when, old/new values and reason. Newest first.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Ok Response"),
            @ApiResponse(responseCode = "403", description = "Forbidden - the user's role is not allowed to view bank account history")
    })
    @GetMapping("/history/{farmerId}")
    public ResponseEntity<?> getHistoryByFarmerId(@PathVariable final Long farmerId) {
        ResponseWrapper rw = ResponseWrapper.createWrapper(List.class);
        if (!farmerBankAccountHistoryService.canViewHistory() || !historyJurisdictionService.canViewFarmer(farmerId)) {
            rw.setErrorCode(HttpStatus.FORBIDDEN.value());
            rw.setErrorMessages(List.of("You are not authorised to view bank account history."));
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(rw);
        }
        List<FarmerBankAccountHistoryResponse> history = farmerBankAccountHistoryService.getHistoryByFarmerId(farmerId);
        rw.setContent(history);
        rw.setTotalRecords((long) history.size());
        return ResponseEntity.ok(rw);
    }

    @PostMapping("/upload-photo")
    public ResponseEntity<ResponseWrapper> upload(@RequestParam("multipartFile") MultipartFile multipartFile,
                         @RequestParam("farmerBankAccountId") String farmerBankAccountId) throws Exception {

        ResponseWrapper rw = ResponseWrapper.createWrapper(FarmerBankAccountResponse.class);

        rw.setContent(farmerBankAccountService.updateBankAccountPhotoPath(multipartFile, farmerBankAccountId));
        return ResponseEntity.ok(rw);
    }
}