package com.macro.mall.portal.agent.local;

import com.macro.mall.agent.domain.model.CommerceModels.CartCandidate;
import com.macro.mall.agent.domain.model.CommerceModels.PromotionQuote;
import com.macro.mall.agent.domain.port.PromotionPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Objects;

public final class LocalPromotionAdapter implements PromotionPort {

    private static final BigDecimal THRESHOLD = new BigDecimal("6800");
    private static final BigDecimal DISCOUNT = new BigDecimal("300");
    private final LocalProductCatalogAdapter catalog;
    private final Clock clock;

    public LocalPromotionAdapter(LocalProductCatalogAdapter catalog, Clock clock) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public PromotionQuote quote(long memberId, List<CartCandidate> candidates) {
        if (memberId < 1 || candidates == null || candidates.isEmpty()) {
            throw new IllegalArgumentException("INVALID_PROMOTION_REQUEST");
        }
        BigDecimal original = BigDecimal.ZERO;
        for (CartCandidate candidate : candidates) {
            Objects.requireNonNull(candidate, "candidate");
            var product = catalog.requireProduct(candidate.productId(), candidate.skuId());
            original = original.add(product.price().multiply(BigDecimal.valueOf(candidate.quantity())));
        }
        boolean eligible = original.compareTo(THRESHOLD) >= 0;
        return new PromotionQuote(original, eligible ? original.subtract(DISCOUNT) : original,
                eligible ? List.of("会员券满6800减300") : List.of(), clock.instant());
    }
}
