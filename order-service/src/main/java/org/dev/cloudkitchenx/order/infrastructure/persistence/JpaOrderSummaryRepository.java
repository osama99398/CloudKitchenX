package org.dev.cloudkitchenx.order.infrastructure.persistence;

import org.dev.cloudkitchenx.order.domain.OrderSummary;
import org.dev.cloudkitchenx.order.domain.OrderSummaryRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaOrderSummaryRepository implements OrderSummaryRepository {

    private final SpringDataOrderSummaryRepository springDataOrderSummaryRepository;

    public JpaOrderSummaryRepository(SpringDataOrderSummaryRepository springDataOrderSummaryRepository) {
        this.springDataOrderSummaryRepository = springDataOrderSummaryRepository;
    }

    @Override
    public OrderSummary save(OrderSummary orderSummary) {
        OrderSummaryViewEntity entity = springDataOrderSummaryRepository.findById(orderSummary.orderId())
                .orElse(new OrderSummaryViewEntity());
        entity.setOrderId(orderSummary.orderId());
        entity.setCustomerUserId(orderSummary.customerUserId());
        entity.setRestaurantId(orderSummary.restaurantId());
        entity.setIdempotencyKey(orderSummary.idempotencyKey());
        entity.setOrderStatus(orderSummary.orderStatus());
        entity.setPaymentStatus(orderSummary.paymentStatus());
        entity.setTotalAmount(orderSummary.totalAmount());
        entity.setLineItemCount(orderSummary.lineItemCount());
        entity.setLastEventType(orderSummary.lastEventType());
        entity.setFailureReason(orderSummary.failureReason());
        entity.setCreatedAt(orderSummary.createdAt());
        entity.setUpdatedAt(orderSummary.updatedAt());
        return toDomain(springDataOrderSummaryRepository.save(entity));
    }

    @Override
    public Optional<OrderSummary> findByOrderId(UUID orderId) {
        return springDataOrderSummaryRepository.findById(orderId).map(this::toDomain);
    }

    @Override
    public void deleteByOrderId(UUID orderId) {
        springDataOrderSummaryRepository.deleteByOrderId(orderId);
    }

    private OrderSummary toDomain(OrderSummaryViewEntity entity) {
        return new OrderSummary(
                entity.getOrderId(),
                entity.getCustomerUserId(),
                entity.getRestaurantId(),
                entity.getIdempotencyKey(),
                entity.getOrderStatus(),
                entity.getPaymentStatus(),
                entity.getTotalAmount(),
                entity.getLineItemCount(),
                entity.getLastEventType(),
                entity.getFailureReason(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}

