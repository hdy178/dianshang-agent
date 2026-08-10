package com.macro.mall.agent.domain.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface OrderQueryPort {
    List<OrderSummary> findOwned(long memberId, String status, int limit);

    record OrderItem(long orderItemId, long productId, String productName, String productPic,
                     BigDecimal unitPrice, int quantity) {
    }

    record OrderSummary(long orderId, String orderSn, long shopId, String shopName,
                        BigDecimal payableAmount, String status, Instant createdAt,
                        List<OrderItem> items) {
    }
}
