package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.*;
import com.pkonto.finledger.security.CurrentUser;
import com.pkonto.finledger.service.InvestmentService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@Tag(
        name = "Investments",
        description = "Fund investments: cash flows, valuations and performance (DPI, RVPI, TVPI, IRR, TWR)"
)
@RestController
@RequestMapping("/api/investments")
public class InvestmentController {

    private final InvestmentService investmentService;

    public InvestmentController(InvestmentService investmentService) {
        this.investmentService = investmentService;
    }

    @PostMapping
    public ResponseEntity<InvestmentResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateInvestmentRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(investmentService.create(CurrentUser.id(jwt), request));
    }

    @GetMapping
    public List<InvestmentResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return investmentService.list(CurrentUser.id(jwt));
    }

    @GetMapping("/{id}")
    public InvestmentResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return investmentService.get(CurrentUser.id(jwt), id);
    }

    @PostMapping("/{id}/cash-flows")
    public ResponseEntity<CashFlowResponse> addCashFlow(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @Valid @RequestBody CreateCashFlowRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(investmentService.addCashFlow(CurrentUser.id(jwt), id, request));
    }

    @GetMapping("/{id}/cash-flows")
    public List<CashFlowResponse> listCashFlows(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return investmentService.listCashFlows(CurrentUser.id(jwt), id);
    }

    @PostMapping("/{id}/valuations")
    public ResponseEntity<ValuationResponse> addValuation(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @Valid @RequestBody CreateValuationRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(investmentService.addValuation(CurrentUser.id(jwt), id, request));
    }

    @GetMapping("/{id}/valuations")
    public List<ValuationResponse> listValuations(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return investmentService.listValuations(CurrentUser.id(jwt), id);
    }

    // asOf is optional: defaults to today
    @GetMapping("/{id}/performance")
    public PerformanceResponse performance(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {

        return investmentService.performance(CurrentUser.id(jwt), id, asOf);
    }
}