package org.dev.cloudkitchenx.order.application;

import org.dev.cloudkitchenx.shared.events.payment.PaymentRequestedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRefundRequestedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationRequestedEvent;

public interface OrderRequestPublisher {

    void publishPaymentRequested(PaymentRequestedEvent event);

    void publishPaymentRefundRequested(PaymentRefundRequestedEvent event);

    void publishInventoryReservationRequested(InventoryReservationRequestedEvent event);
}

