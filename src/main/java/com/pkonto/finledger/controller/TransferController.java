package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    public void transfer(
            @Valid @RequestBody TransferRequest request) {

        transferService.transfer(request);
    }
}