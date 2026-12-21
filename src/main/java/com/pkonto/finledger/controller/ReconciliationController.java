package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.ReconciliationRunResponse;
import com.pkonto.finledger.dto.ReconciliationRunSummary;
import com.pkonto.finledger.security.CurrentUser;
import com.pkonto.finledger.service.ReconciliationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@Tag(
        name = "Reconciliation",
        description = "Reconcile a custodian statement (CSV) against the ledger and review past runs"
)
@RestController
@RequestMapping("/api/accounts/{accountId}/reconciliations")
public class ReconciliationController {

    private final ReconciliationService reconciliationService;

    public ReconciliationController(ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ReconciliationRunResponse> reconcile(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long accountId,
            @RequestParam("file") MultipartFile file,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) throws IOException {

        try (Reader reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {
            ReconciliationRunResponse response = reconciliationService.reconcile(
                    CurrentUser.id(jwt), accountId, from, to, file.getOriginalFilename(), reader);

            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        }
    }

    @GetMapping
    public List<ReconciliationRunSummary> listRuns(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long accountId) {

        return reconciliationService.listRuns(CurrentUser.id(jwt), accountId);
    }

    @GetMapping("/{runId}")
    public ReconciliationRunResponse getRun(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long accountId,
            @PathVariable Long runId) {

        return reconciliationService.getRun(CurrentUser.id(jwt), accountId, runId);
    }
}