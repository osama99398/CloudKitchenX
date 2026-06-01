package org.dev.cloudkitchenx.payment.api;

import org.dev.cloudkitchenx.payment.application.PaymentApplicationService;
import org.dev.cloudkitchenx.payment.domain.PaymentRecord;
import org.dev.cloudkitchenx.shared.api.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequestMapping("/v1/payments")
public class PaymentController {

    private final PaymentApplicationService paymentApplicationService;

    public PaymentController(PaymentApplicationService paymentApplicationService) {
        this.paymentApplicationService = paymentApplicationService;
    }

    @GetMapping("/orders/{orderId}")
    public ApiResponse<PaymentResponse> getPaymentForOrder(@PathVariable UUID orderId) {
        return ApiResponse.success(PaymentResponse.from(paymentApplicationService.getPaymentForOrder(orderId)));
    }

    public record PaymentResponse(
            String paymentId,
            String orderId,
            String idempotencyKey,
            BigDecimal amount,
            String status,
            int attemptCount,
            String externalReference,
            String lastError,
            String createdAt,
            String updatedAt
    ) {
        private static PaymentResponse from(PaymentRecord paymentRecord) {
            return new PaymentResponse(
                    paymentRecord.paymentId().toString(),
                    paymentRecord.orderId().toString(),
                    paymentRecord.idempotencyKey(),
                    paymentRecord.amount(),
                    paymentRecord.status().name(),
                    paymentRecord.attemptCount(),
                    paymentRecord.externalReference(),
                    paymentRecord.lastError(),
                    paymentRecord.createdAt().toString(),
                    paymentRecord.updatedAt().toString()
            );
        }
    }
}

