package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.FeeTermsResponse;
import com.pkonto.finledger.dto.ManagementFeeResponse;
import com.pkonto.finledger.dto.SetFeeTermsRequest;
import com.pkonto.finledger.dto.WaterfallResponse;
import com.pkonto.finledger.fees.WaterfallBasis;
import com.pkonto.finledger.security.CurrentUser;
import com.pkonto.finledger.service.FeeService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@Tag(
        name = "Fees",
        description = "Fund fee terms, management fee schedules and the carried interest waterfall"
)
@RestController
@RequestMapping("/api/investments/{id}")
public class FeeController {

    private final FeeService feeService;

    public FeeController(FeeService feeService) {
        this.feeService = feeService;
    }

    @PutMapping("/fee-terms")
    public FeeTermsResponse setTerms(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @Valid @RequestBody SetFeeTermsRequest request) {

        return feeService.setTerms(CurrentUser.id(jwt), id, request);
    }

    @GetMapping("/fee-terms")
    public FeeTermsResponse getTerms(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return feeService.getTerms(CurrentUser.id(jwt), id);
    }

    @GetMapping("/fees")
    public ManagementFeeResponse managementFees(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

        return feeService.managementFees(CurrentUser.id(jwt), id, from, to);
    }

    // asOf defaults to today; basis defaults to REALISED
    @GetMapping("/waterfall")
    public WaterfallResponse waterfall(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(required = false) WaterfallBasis basis) {

        return feeService.waterfall(CurrentUser.id(jwt), id, asOf, basis);
    }
}