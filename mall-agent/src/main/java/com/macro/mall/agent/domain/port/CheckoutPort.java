package com.macro.mall.agent.domain.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface CheckoutPort {
    CartSnapshot queryCart(long memberId);

    CheckoutPreview preview(long memberId, PreviewRequest request);

    PendingWrite prepareOrder(long conversationId, long memberId, String previewToken,
                              String idempotencyKey);

    record CartLine(long cartItemId, long productId, long skuId, long shopId, String shopName,
                    String productName, String productPic, BigDecimal unitPrice, int quantity,
                    BigDecimal subtotal) {
    }

    record CartSnapshot(List<CartLine> items, BigDecimal totalAmount) {
    }

    record PreviewRequest(List<Long> cartItemIds, long addressId, Long couponId,
                          String paymentMethod) {
    }

    record ShopPreview(long shopId, String shopName, BigDecimal subtotal,
                       List<CartLine> items) {
    }

    record CheckoutPreview(String previewToken, long addressId, BigDecimal payableAmount,
                           List<ShopPreview> shops, Instant expiresAt) {
    }

    record PendingWrite(long pendingActionId, String actionType, String status, Instant expiresAt) {
    }
}
