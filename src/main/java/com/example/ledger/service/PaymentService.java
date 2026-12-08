package com.example.ledger.service;

import com.example.ledger.dto.PaymentRequest;
import com.example.ledger.dto.PaymentResponse;
import com.example.ledger.entity.EntryType;
import com.example.ledger.entity.LedgerEntry;
import com.example.ledger.entity.Payment;
import com.example.ledger.entity.PaymentStatus;
import com.example.ledger.exception.PaymentValidationException;
import com.example.ledger.exception.ResourceNotFoundException;
import com.example.ledger.repository.LedgerEntryRepository;
import com.example.ledger.repository.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Service
public class PaymentService {

    private static final String IDEMPOTENCY_PREFIX = "idempotency:";
    private static final String PAYMENT_CACHE_PREFIX = "payment:";

    private final PaymentRepository paymentRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    public PaymentService(PaymentRepository paymentRepository,
                          LedgerEntryRepository ledgerEntryRepository,
                          RedisTemplate<String, Object> redisTemplate,
                          ObjectMapper objectMapper) {
        this.paymentRepository = paymentRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PaymentResponse processPayment(String idempotencyKey, PaymentRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new PaymentValidationException("Idempotency-Key header is required");
        }
        if (request.sourceAccountId().equalsIgnoreCase(request.destinationAccountId())) {
            throw new PaymentValidationException("Source and destination accounts cannot be the same");
        }

        String idemCacheKey = IDEMPOTENCY_PREFIX + idempotencyKey;
        Object cachedResponse = redisTemplate.opsForValue().get(idemCacheKey);
        if (cachedResponse != null) {
            PaymentResponse replay = objectMapper.convertValue(cachedResponse, PaymentResponse.class);
            return new PaymentResponse(
                    replay.paymentReference(),
                    replay.sourceAccountId(),
                    replay.destinationAccountId(),
                    replay.amount(),
                    replay.currency(),
                    replay.status(),
                    true
            );
        }

        // Database fallback check in case Redis entry evicted early
        var existingPayment = paymentRepository.findByIdempotencyKey(idempotencyKey);
        if (existingPayment.isPresent()) {
            Payment p = existingPayment.get();
            return new PaymentResponse(p.getPaymentReference(), p.getSourceAccountId(),
                    p.getDestinationAccountId(), p.getAmount(), p.getCurrency(), p.getStatus(), true);
        }

        String paymentRef = "PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Payment payment = new Payment(
                paymentRef,
                idempotencyKey,
                request.sourceAccountId(),
                request.destinationAccountId(),
                request.amount(),
                request.currency().toUpperCase(),
                PaymentStatus.COMPLETED
        );
        paymentRepository.save(payment);

        // Double-entry ledger records (Debit source, Credit destination)
        LedgerEntry debitEntry = new LedgerEntry(paymentRef, request.sourceAccountId(), EntryType.DEBIT, request.amount());
        LedgerEntry creditEntry = new LedgerEntry(paymentRef, request.destinationAccountId(), EntryType.CREDIT, request.amount());
        ledgerEntryRepository.saveAll(List.of(debitEntry, creditEntry));

        PaymentResponse response = new PaymentResponse(
                payment.getPaymentReference(),
                payment.getSourceAccountId(),
                payment.getDestinationAccountId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                false
        );

        redisTemplate.opsForValue().set(idemCacheKey, response, Duration.ofHours(24));
        redisTemplate.opsForValue().set(PAYMENT_CACHE_PREFIX + paymentRef, response, Duration.ofMinutes(10));

        return response;
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentByReference(String paymentReference) {
        String cacheKey = PAYMENT_CACHE_PREFIX + paymentReference;
        Object cached = redisTemplate.opsForValue().get(cacheKey);
        if (cached != null) {
            return objectMapper.convertValue(cached, PaymentResponse.class);
        }

        Payment payment = paymentRepository.findByPaymentReference(paymentReference)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentReference));

        PaymentResponse response = new PaymentResponse(
                payment.getPaymentReference(),
                payment.getSourceAccountId(),
                payment.getDestinationAccountId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                false
        );

        redisTemplate.opsForValue().set(cacheKey, response, Duration.ofMinutes(10));
        return response;
    }
}
