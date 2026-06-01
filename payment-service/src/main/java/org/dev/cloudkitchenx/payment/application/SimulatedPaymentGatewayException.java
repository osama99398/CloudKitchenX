package org.dev.cloudkitchenx.payment.application;

class SimulatedPaymentGatewayException extends RuntimeException {

    SimulatedPaymentGatewayException(String message) {
        super(message);
    }
}

