package com.example.ledger.service;

import com.example.ledger.dto.PaymentRequest;
import com.example.ledger.dto.PaymentResponse;
import com.example.ledger.entity.Payment;
import com.example.ledger.entity.PaymentStatus;
import com.example.ledger.exception.PaymentValidationException;
import com.example.ledger.repository.LedgerEntryRepository;
import com.example.ledger.repository.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @Mock
    private RedisTemplate<String, Object> redisTemplate;

    @Mock
    private ValueOperations<String, Object> valueOperations;

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        paymentService = new PaymentService(paymentRepository, ledgerEntryRepository, redisTemplate, new ObjectMapper());
    }

    @Test
    void shouldProcessNewPaymentAndRecordDoubleEntryLedger() {
        PaymentRequest request = new PaymentRequest("ACC-1001", "ACC-2002", new BigDecimal("500.00"), "INR");
        when(valueOperations.get("idempotency:KEY-123")).thenReturn(null);
        when(paymentRepository.findByIdempotencyKey("KEY-123")).thenReturn(Optional.empty());

        PaymentResponse response = paymentService.processPayment("KEY-123", request);

        assertNotNull(response.paymentReference());
        assertEquals(PaymentStatus.COMPLETED, response.status());
        assertFalse(response.idempotentReplay());
        verify(paymentRepository, times(1)).save(any(Payment.class));
        verify(ledgerEntryRepository, times(1)).saveAll(argThat(entries -> {
            int count = 0;
            for (var ignored : entries) count++;
            return count == 2;
        }));
    }

    @Test
    void shouldReturnCachedReplayWhenIdempotencyKeyAlreadyProcessed() {
        PaymentRequest request = new PaymentRequest("ACC-1001", "ACC-2002", new BigDecimal("500.00"), "INR");
        PaymentResponse existing = new PaymentResponse(
                "PAY-ABCD1234", "ACC-1001", "ACC-2002", new BigDecimal("500.00"), "INR", PaymentStatus.COMPLETED, false
        );
        when(valueOperations.get("idempotency:KEY-123")).thenReturn(existing);

        PaymentResponse response = paymentService.processPayment("KEY-123", request);

        assertTrue(response.idempotentReplay());
        assertEquals("PAY-ABCD1234", response.paymentReference());
        verify(paymentRepository, never()).save(any());
        verify(ledgerEntryRepository, never()).saveAll(any());
    }

    @Test
    void shouldThrowExceptionWhenSourceAndDestinationAreIdentical() {
        PaymentRequest request = new PaymentRequest("ACC-1001", "ACC-1001", new BigDecimal("100.00"), "INR");

        assertThrows(PaymentValidationException.class, () -> paymentService.processPayment("KEY-999", request));
        verify(paymentRepository, never()).save(any());
    }
}
