package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

@Tag(
        name = "Transfers",
        description = "Transfer funds between accounts"
)
@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    public ResponseEntity<Void> transfer(
            @Valid @RequestBody TransferRequest request) {

        transferService.transfer(request);

        return ResponseEntity.noContent().build();
    }
}