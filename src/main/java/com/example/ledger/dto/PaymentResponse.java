package com.example.ledger.dto;

import com.example.ledger.entity.PaymentStatus;
import java.math.BigDecimal;

public record PaymentResponse(
        String paymentReference,
        String sourceAccountId,
        String destinationAccountId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        boolean idempotentReplay
) {}
