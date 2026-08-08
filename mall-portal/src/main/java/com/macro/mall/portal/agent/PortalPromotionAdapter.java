package com.macro.mall.portal.agent;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.application.AgentClock;
import com.macro.mall.agent.domain.model.CommerceModels.CartCandidate;
import com.macro.mall.agent.domain.model.CommerceModels.PromotionQuote;
import com.macro.mall.agent.domain.port.PromotionPort;
import com.macro.mall.model.OmsCartItem;
import com.macro.mall.portal.domain.CartPromotionItem;
import com.macro.mall.portal.service.OmsPromotionService;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class PortalPromotionAdapter implements PromotionPort {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int MAX_MESSAGE_LENGTH = 256;
    private static final Set<String> SENSITIVE_MARKERS = Set.of(
            "authorization", "bearer", "api_key", "api-key", "apikey", "token",
            "secret", "password", "sk-");

    private final OmsPromotionService promotions;
    private final AgentClock clock;

    public PortalPromotionAdapter(OmsPromotionService promotions, AgentClock clock) {
        this.promotions = Objects.requireNonNull(promotions, "promotions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public PromotionQuote quote(long memberId, List<CartCandidate> candidates) {
        if (memberId < 1) {
            throw new IllegalArgumentException("memberId must be positive");
        }
        if (candidates == null || candidates.isEmpty()) {
            return emptyQuote();
        }
        List<OmsCartItem> request = candidates.stream().map(candidate -> {
            Objects.requireNonNull(candidate, "candidate");
            OmsCartItem item = new OmsCartItem();
            item.setMemberId(memberId);
            item.setProductId(candidate.productId());
            item.setProductSkuId(candidate.skuId());
            item.setQuantity(candidate.quantity());
            return item;
        }).toList();

        List<CartPromotionItem> result = promotions.calcCartPromotion(request);
        if (result == null || result.isEmpty()) {
            throw AgentApplicationException.badGateway("INVALID_PROMOTION_RESULT");
        }

        BigDecimal originalAmount = ZERO;
        BigDecimal payableAmount = ZERO;
        LinkedHashSet<String> messages = new LinkedHashSet<>();
        for (CartPromotionItem item : result) {
            validate(item);
            BigDecimal quantity = BigDecimal.valueOf(item.getQuantity());
            originalAmount = originalAmount.add(item.getPrice().multiply(quantity));
            payableAmount = payableAmount.add(
                    item.getPrice().subtract(item.getReduceAmount()).multiply(quantity));
            String message = safeMessage(item.getPromotionMessage());
            if (message != null) {
                messages.add(message);
            }
        }
        return new PromotionQuote(originalAmount, payableAmount, List.copyOf(messages), clock.now());
    }

    private PromotionQuote emptyQuote() {
        return new PromotionQuote(ZERO, ZERO, List.of(), clock.now());
    }

    private static void validate(CartPromotionItem item) {
        if (item == null || item.getPrice() == null || item.getReduceAmount() == null
                || item.getQuantity() == null || item.getQuantity() < 1
                || item.getPrice().signum() < 0 || item.getReduceAmount().signum() < 0
                || item.getReduceAmount().compareTo(item.getPrice()) > 0) {
            throw AgentApplicationException.badGateway("INVALID_PROMOTION_RESULT");
        }
    }

    private static String safeMessage(String message) {
        if (message == null) {
            return null;
        }
        String normalized = message.strip();
        if (normalized.isEmpty() || normalized.length() > MAX_MESSAGE_LENGTH
                || normalized.indexOf('<') >= 0 || normalized.indexOf('>') >= 0
                || normalized.codePoints().anyMatch(Character::isISOControl)) {
            return null;
        }
        String lower = normalized.toLowerCase(Locale.ROOT);
        return SENSITIVE_MARKERS.stream().anyMatch(lower::contains) ? null : normalized;
    }
}
