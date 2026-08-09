package com.macro.mall.portal.enterprise.consumer;

import java.math.BigDecimal;
import java.util.List;

public final class ConsumerCommerceModels {
    private ConsumerCommerceModels() {
    }

    public record AddCartRequest(long productId, long skuId, int quantity, String idempotencyKey) {
    }

    public record CartItemView(long cartItemId, long productId, long skuId, long shopId,
                               String productName, String productPic, BigDecimal unitPrice, int quantity) {
    }

    public record CheckoutRequest(List<Long> cartItemIds, long addressId, Long couponId, String paymentMethod) {
    }

    public record CheckoutItem(long cartItemId, long productId, long skuId, String productName,
                               String productPic, BigDecimal unitPrice, int quantity, BigDecimal subtotal) {
    }

    public record ShopCheckout(long shopId, String shopName, List<CheckoutItem> items, BigDecimal subtotal) {
    }

    public record CheckoutView(long checkoutId, String checkoutNo, String status, BigDecimal payableAmount,
                               List<ShopCheckout> shops) {
    }

    public record ChildOrder(long orderId, String orderSn, long shopId, String shopName,
                             BigDecimal payableAmount, String status) {
    }

    public record OrderCreation(long checkoutId, String checkoutNo, List<ChildOrder> childOrders) {
        public List<Long> orderIds() {
            return childOrders.stream().map(ChildOrder::orderId).toList();
        }
    }

    public record PaymentView(long checkoutId, String transactionNo, BigDecimal amount, String status) {
    }

    public record ShipmentView(long orderId, String trackingNumber, String status) {
    }

    public record OrderStatusView(long orderId, String status) {
    }

    public record ReturnRequest(long orderId, long orderItemId, String reason, String idempotencyKey) {
    }

    public record ReturnView(long returnId, long orderId, long orderItemId, String status) {
    }
}
