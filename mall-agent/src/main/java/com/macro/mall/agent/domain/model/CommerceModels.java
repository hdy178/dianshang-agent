package com.macro.mall.agent.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CommerceModels {

    public record CartCandidate(long productId, long skuId, int quantity) {

        public CartCandidate {
            if (productId < 1 || skuId < 1 || quantity < 1 || quantity > 5) {
                throw new IllegalArgumentException("Invalid cart candidate");
            }
        }
    }

    public record CartActionPayload(long productId, long skuId, int quantity) {

        public CartActionPayload {
            if (productId < 1 || skuId < 1 || quantity < 1 || quantity > 5) {
                throw new IllegalArgumentException("Invalid cart action");
            }
        }
    }

    public record PromotionQuote(BigDecimal originalAmount, BigDecimal payableAmount,
                                 List<String> appliedPromotions, Instant observedAt) {
    }

    public record CartMutationResult(Long cartItemId, int quantity, boolean replayed) {
    }

    public record MemberPreferences(Set<Long> brandIds, Set<Long> categoryIds,
                                    BigDecimal typicalBudget, Map<String, String> attributes) {

        public static MemberPreferences empty() {
            return new MemberPreferences(Set.of(), Set.of(), null, Map.of());
        }
    }

    private CommerceModels() {
    }
}
