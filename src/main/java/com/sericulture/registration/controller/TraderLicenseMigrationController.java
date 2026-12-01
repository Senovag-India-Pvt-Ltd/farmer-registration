package com.sericulture.registration.controller;

import com.sericulture.registration.model.ResponseWrapper;
import com.sericulture.registration.service.tradermigration.LegacyTraderFile;
import com.sericulture.registration.service.tradermigration.TraderLicenseMigrationService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** SR-016: migrate the legacy trader licence register without re-issuing licences or creating duplicates. */
@RestController
@RequestMapping("/v1/trader-license-migration")
public class TraderLicenseMigrationController {

    private final TraderLicenseMigrationService service;

    public TraderLicenseMigrationController(TraderLicenseMigrationService service) {
        this.service = service;
    }

    @ExceptionHandler(TraderLicenseMigrationService.MigrationException.class)
    public ResponseEntity<ResponseWrapper<Object>> handle(TraderLicenseMigrationService.MigrationException e) {
        ResponseWrapper<Object> rw = new ResponseWrapper<>();
        rw.setErrorCode(-1);
        rw.setErrorMessages(List.of(e.getMessage()));
        rw.setContent(Map.of("error", true, "error_description", e.getMessage()));
        return ResponseEntity.ok(rw);
    }

    @Operation(summary = "Download the legacy trader register template (CSV)")
    @GetMapping("/template")
    public ResponseEntity<byte[]> template() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"legacy-trader-licence-template.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(LegacyTraderFile.templateCsv());
    }

    @Operation(summary = "Import the legacy trader register: existing licences are preserved and linked, missing ones created with their original number")
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ResponseWrapper<Object>> importFile(@RequestParam("file") MultipartFile file) {
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new TraderLicenseMigrationService.MigrationException("The file could not be read.");
        }
        return ok(service.importFile(file.getOriginalFilename(), bytes));
    }

    @Operation(summary = "Retrieve a trader licence and verify its migration")
    @GetMapping("/verify")
    public ResponseEntity<ResponseWrapper<Object>> verify(@RequestParam("licenceNumber") String licenceNumber) {
        return ok(service.verify(licenceNumber));
    }

    @Operation(summary = "Licence numbers held by more than one separate trader licence")
    @GetMapping("/duplicates")
    public ResponseEntity<ResponseWrapper<Object>> duplicates() {
        return ok(service.duplicates());
    }

    @Operation(summary = "Recent import runs")
    @GetMapping("/imports")
    public ResponseEntity<ResponseWrapper<Object>> history() {
        return ok(service.history());
    }

    @Operation(summary = "Rejected rows of an import run")
    @GetMapping("/imports/{importId}/errors")
    public ResponseEntity<ResponseWrapper<Object>> errors(@PathVariable Long importId) {
        return ok(service.errors(importId));
    }

    private static ResponseEntity<ResponseWrapper<Object>> ok(Object content) {
        ResponseWrapper<Object> rw = new ResponseWrapper<>();
        rw.setContent(content);
        return ResponseEntity.ok(rw);
    }
}
