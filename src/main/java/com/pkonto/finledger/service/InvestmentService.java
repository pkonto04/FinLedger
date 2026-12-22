package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.*;
import com.pkonto.finledger.entity.FundInvestment;
import com.pkonto.finledger.entity.InvestmentCashFlow;
import com.pkonto.finledger.entity.InvestmentValuation;
import com.pkonto.finledger.performance.FundCashFlow;
import com.pkonto.finledger.performance.PerformanceCalculator;
import com.pkonto.finledger.performance.PerformanceMetrics;
import com.pkonto.finledger.performance.Valuation;
import com.pkonto.finledger.repository.FundInvestmentRepository;
import com.pkonto.finledger.repository.InvestmentCashFlowRepository;
import com.pkonto.finledger.repository.InvestmentValuationRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

@Service
public class InvestmentService {

    private final FundInvestmentRepository investmentRepository;
    private final InvestmentCashFlowRepository cashFlowRepository;
    private final InvestmentValuationRepository valuationRepository;
    private final PerformanceCalculator calculator;

    public InvestmentService(FundInvestmentRepository investmentRepository,
                             InvestmentCashFlowRepository cashFlowRepository,
                             InvestmentValuationRepository valuationRepository,
                             PerformanceCalculator calculator) {
        this.investmentRepository = investmentRepository;
        this.cashFlowRepository = cashFlowRepository;
        this.valuationRepository = valuationRepository;
        this.calculator = calculator;
    }

    // ---------- investments ----------

    @Transactional
    public InvestmentResponse create(Long userId, CreateInvestmentRequest request) {
        FundInvestment investment = investmentRepository.save(new FundInvestment(
                userId, request.fundName().trim(), request.currency(), request.commitment()));
        return InvestmentResponse.from(investment);
    }

    @Transactional(readOnly = true)
    public List<InvestmentResponse> list(Long userId) {
        return investmentRepository.findByUserIdOrderByIdAsc(userId)
                .stream()
                .map(InvestmentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public InvestmentResponse get(Long userId, Long investmentId) {
        return InvestmentResponse.from(requireInvestment(userId, investmentId));
    }

    // ---------- cash flows ----------

    @Transactional
    public CashFlowResponse addCashFlow(Long userId, Long investmentId, CreateCashFlowRequest request) {
        requireInvestment(userId, investmentId);
        requireNotInFuture(request.date());

        String reference = (request.reference() == null || request.reference().isBlank())
                ? null : request.reference().trim();

        InvestmentCashFlow flow = cashFlowRepository.save(new InvestmentCashFlow(
                investmentId, request.date(), request.type(), request.amount(), reference));
        return CashFlowResponse.from(flow);
    }

    @Transactional(readOnly = true)
    public List<CashFlowResponse> listCashFlows(Long userId, Long investmentId) {
        requireInvestment(userId, investmentId);
        return cashFlowRepository.findByInvestmentIdOrderByFlowDateAscIdAsc(investmentId)
                .stream()
                .map(CashFlowResponse::from)
                .toList();
    }

    // ---------- valuations ----------

    @Transactional
    public ValuationResponse addValuation(Long userId, Long investmentId, CreateValuationRequest request) {
        requireInvestment(userId, investmentId);
        requireNotInFuture(request.date());

        if (valuationRepository.existsByInvestmentIdAndValuationDate(investmentId, request.date())) {
            throw duplicateValuation(request.date());
        }
        try {
            InvestmentValuation valuation = valuationRepository.saveAndFlush(
                    new InvestmentValuation(investmentId, request.date(), request.nav()));
            return ValuationResponse.from(valuation);
        } catch (DataIntegrityViolationException raceLost) {
            // Two requests for the same date at the same moment: the unique constraint decides
            throw duplicateValuation(request.date());
        }
    }

    @Transactional(readOnly = true)
    public List<ValuationResponse> listValuations(Long userId, Long investmentId) {
        requireInvestment(userId, investmentId);
        return valuationRepository.findByInvestmentIdOrderByValuationDateAsc(investmentId)
                .stream()
                .map(ValuationResponse::from)
                .toList();
    }

    // ---------- performance ----------

    @Transactional(readOnly = true)
    public PerformanceResponse performance(Long userId, Long investmentId, LocalDate asOf) {
        FundInvestment investment = requireInvestment(userId, investmentId);

        LocalDate date = (asOf != null) ? asOf : LocalDate.now();
        requireNotInFuture(date);

        List<FundCashFlow> flows = cashFlowRepository.findByInvestmentIdOrderByFlowDateAscIdAsc(investmentId)
                .stream()
                .map(InvestmentCashFlow::toFundCashFlow)
                .toList();
        List<Valuation> valuations = valuationRepository.findByInvestmentIdOrderByValuationDateAsc(investmentId)
                .stream()
                .map(InvestmentValuation::toValuation)
                .toList();

        PerformanceMetrics metrics = calculator.calculate(flows, valuations, date);
        return PerformanceResponse.from(investment, metrics);
    }

    // ---------- helpers ----------

    // Someone else's investment is reported as "not found", like accounts
    private FundInvestment requireInvestment(Long userId, Long investmentId) {
        return investmentRepository.findByIdAndUserId(investmentId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Investment not found"));
    }

    private static void requireNotInFuture(LocalDate date) {
        if (date.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date " + date + " is in the future");
        }
    }

    private static ResponseStatusException duplicateValuation(LocalDate date) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "A valuation for " + date + " already exists");
    }
}