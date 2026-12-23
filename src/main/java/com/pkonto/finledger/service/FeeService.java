package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.FeeTermsResponse;
import com.pkonto.finledger.dto.ManagementFeeResponse;
import com.pkonto.finledger.dto.SetFeeTermsRequest;
import com.pkonto.finledger.dto.WaterfallResponse;
import com.pkonto.finledger.entity.FundInvestment;
import com.pkonto.finledger.entity.InvestmentCashFlow;
import com.pkonto.finledger.entity.InvestmentFeeTerms;
import com.pkonto.finledger.entity.InvestmentValuation;
import com.pkonto.finledger.fees.FeeTerms;
import com.pkonto.finledger.fees.ManagementFeeCalculator;
import com.pkonto.finledger.fees.WaterfallBasis;
import com.pkonto.finledger.fees.WaterfallCalculator;
import com.pkonto.finledger.fees.WaterfallResult;
import com.pkonto.finledger.performance.FundCashFlow;
import com.pkonto.finledger.performance.PerformanceCalculator;
import com.pkonto.finledger.performance.PerformanceMetrics;
import com.pkonto.finledger.performance.Valuation;
import com.pkonto.finledger.repository.FundInvestmentRepository;
import com.pkonto.finledger.repository.InvestmentCashFlowRepository;
import com.pkonto.finledger.repository.InvestmentFeeTermsRepository;
import com.pkonto.finledger.repository.InvestmentValuationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class FeeService {

    private static final long MAX_FEE_RANGE_DAYS = 7_305;   // 20 years

    private final FundInvestmentRepository investmentRepository;
    private final InvestmentFeeTermsRepository termsRepository;
    private final InvestmentCashFlowRepository cashFlowRepository;
    private final InvestmentValuationRepository valuationRepository;
    private final ManagementFeeCalculator managementFeeCalculator;
    private final WaterfallCalculator waterfallCalculator;
    private final PerformanceCalculator performanceCalculator;

    public FeeService(FundInvestmentRepository investmentRepository,
                      InvestmentFeeTermsRepository termsRepository,
                      InvestmentCashFlowRepository cashFlowRepository,
                      InvestmentValuationRepository valuationRepository,
                      ManagementFeeCalculator managementFeeCalculator,
                      WaterfallCalculator waterfallCalculator,
                      PerformanceCalculator performanceCalculator) {
        this.investmentRepository = investmentRepository;
        this.termsRepository = termsRepository;
        this.cashFlowRepository = cashFlowRepository;
        this.valuationRepository = valuationRepository;
        this.managementFeeCalculator = managementFeeCalculator;
        this.waterfallCalculator = waterfallCalculator;
        this.performanceCalculator = performanceCalculator;
    }

    // ---------- terms ----------

    @Transactional
    public FeeTermsResponse setTerms(Long userId, Long investmentId, SetFeeTermsRequest request) {
        requireInvestment(userId, investmentId);
        FeeTerms terms = toFeeTerms(request);

        InvestmentFeeTerms row = termsRepository.findById(investmentId)
                .orElseGet(() -> new InvestmentFeeTerms(investmentId));
        row.update(terms);
        return FeeTermsResponse.from(termsRepository.save(row));
    }

    @Transactional(readOnly = true)
    public FeeTermsResponse getTerms(Long userId, Long investmentId) {
        requireInvestment(userId, investmentId);
        return FeeTermsResponse.from(requireTerms(investmentId));
    }

    // ---------- management fee ----------

    @Transactional(readOnly = true)
    public ManagementFeeResponse managementFees(Long userId, Long investmentId, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'to' must be on or after 'from'");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_FEE_RANGE_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The range may be at most 20 years");
        }

        FundInvestment investment = requireInvestment(userId, investmentId);
        FeeTerms terms = requireTerms(investmentId).toFeeTerms();

        var schedule = managementFeeCalculator.calculate(
                investment.getCommitment(), terms, cashFlows(investmentId), from, to);

        return ManagementFeeResponse.from(investmentId, investment.getCurrency(), schedule);
    }

    // ---------- waterfall ----------

    @Transactional(readOnly = true)
    public WaterfallResponse waterfall(Long userId, Long investmentId, LocalDate asOf, WaterfallBasis basis) {
        LocalDate date = (asOf != null) ? asOf : LocalDate.now();
        if (date.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date " + date + " is in the future");
        }
        WaterfallBasis mode = (basis != null) ? basis : WaterfallBasis.REALISED;

        FundInvestment investment = requireInvestment(userId, investmentId);
        FeeTerms terms = requireTerms(investmentId).toFeeTerms();
        List<FundCashFlow> flows = cashFlows(investmentId);

        // Reuse the performance calculator: distributed to date and the rolled-forward NAV
        PerformanceMetrics metrics = performanceCalculator.calculate(flows, valuations(investmentId), date);

        BigDecimal nav = (mode == WaterfallBasis.HYPOTHETICAL_LIQUIDATION) ? metrics.nav() : null;
        BigDecimal distributable = (nav != null) ? metrics.distributed().add(nav) : metrics.distributed();

        WaterfallResult result = waterfallCalculator.calculate(flows, distributable, date, terms);

        return WaterfallResponse.from(investmentId, investment.getCurrency(), mode,
                metrics.distributed(), nav, result);
    }

    // ---------- helpers ----------

    private FundInvestment requireInvestment(Long userId, Long investmentId) {
        return investmentRepository.findByIdAndUserId(investmentId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Investment not found"));
    }

    private InvestmentFeeTerms requireTerms(Long investmentId) {
        return termsRepository.findById(investmentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No fee terms have been set for this investment"));
    }

    // Field checks are in the request; cross-field rules live in FeeTerms itself
    private static FeeTerms toFeeTerms(SetFeeTermsRequest r) {
        try {
            return new FeeTerms(r.feeStartDate(), r.investmentPeriodEnd(), r.investmentPeriodRate(),
                    r.postInvestmentPeriodRate(), r.hurdleRate(), r.carryRate(), r.catchUpRate());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    private List<FundCashFlow> cashFlows(Long investmentId) {
        return cashFlowRepository.findByInvestmentIdOrderByFlowDateAscIdAsc(investmentId)
                .stream()
                .map(InvestmentCashFlow::toFundCashFlow)
                .toList();
    }

    private List<Valuation> valuations(Long investmentId) {
        return valuationRepository.findByInvestmentIdOrderByValuationDateAsc(investmentId)
                .stream()
                .map(InvestmentValuation::toValuation)
                .toList();
    }
}