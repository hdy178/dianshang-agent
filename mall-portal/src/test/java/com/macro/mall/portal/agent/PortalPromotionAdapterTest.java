package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.application.AgentClock;
import com.macro.mall.agent.domain.model.CommerceModels.CartCandidate;
import com.macro.mall.agent.domain.model.CommerceModels.PromotionQuote;
import com.macro.mall.portal.domain.CartPromotionItem;
import com.macro.mall.portal.service.OmsPromotionService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PortalPromotionAdapterTest {

    private static final Instant NOW = Instant.parse("2026-08-09T08:00:00Z");

    @Mock
    private OmsPromotionService promotions;

    private PortalPromotionAdapter adapter;

    @BeforeEach
    void setUp() {
        AgentClock clock = () -> NOW;
        adapter = new PortalPromotionAdapter(promotions, clock);
    }

    @Test
    void delegatesFreshCandidatesWithAuthenticatedMemberOnly() {
        when(promotions.calcCartPromotion(anyList())).thenReturn(List.of(
                promotionItem("100.00", "10.00", 2, "member offer")));

        adapter.quote(42L, List.of(new CartCandidate(10L, 11L, 2)));

        verify(promotions).calcCartPromotion(argThat(items -> {
            assertThat(items).singleElement().satisfies(item -> {
                assertThat(item.getMemberId()).isEqualTo(42L);
                assertThat(item.getProductId()).isEqualTo(10L);
                assertThat(item.getProductSkuId()).isEqualTo(11L);
                assertThat(item.getQuantity()).isEqualTo(2);
                assertThat(item.getId()).isNull();
                assertThat(item.getPrice()).isNull();
                assertThat(item.getMemberNickname()).isNull();
            });
            return true;
        }));
    }

    @Test
    void usesAuthoritativeReturnedPriceAndPerItemReductionWithQuantityExactlyOnce() {
        when(promotions.calcCartPromotion(anyList())).thenReturn(List.of(
                promotionItem("120.00", "20.00", 3, "campaign"),
                promotionItem("50.00", "0.00", 2, "no promotion")));

        PromotionQuote quote = adapter.quote(42L, List.of(
                new CartCandidate(10L, 11L, 3), new CartCandidate(20L, 21L, 2)));

        assertThat(quote.originalAmount()).isEqualByComparingTo("460.00");
        assertThat(quote.payableAmount()).isEqualByComparingTo("400.00");
        assertThat(quote.observedAt()).isEqualTo(NOW);
    }

    @Test
    void promotionMessagesAreNonblankDeterministicAndDeduplicated() {
        when(promotions.calcCartPromotion(anyList())).thenReturn(List.of(
                promotionItem("10", "1", 1, "  member offer  "),
                promotionItem("10", "1", 1, ""),
                promotionItem("10", "1", 1, "member offer"),
                promotionItem("10", "1", 1, "seasonal")));

        PromotionQuote quote = adapter.quote(42L, List.of(new CartCandidate(10L, 11L, 1)));

        assertThat(quote.appliedPromotions()).containsExactly("member offer", "seasonal");
    }

    @Test
    void unsafeOrCredentialLikePromotionMessagesAreNotExposed() {
        when(promotions.calcCartPromotion(anyList())).thenReturn(List.of(
                promotionItem("10", "0", 1, "<b>offer</b>"),
                promotionItem("10", "0", 1, "Authorization: Bearer leaked"),
                promotionItem("10", "0", 1, "safe offer")));

        PromotionQuote quote = adapter.quote(42L, List.of(new CartCandidate(10L, 11L, 1)));

        assertThat(quote.appliedPromotions()).containsExactly("safe offer");
    }

    @Test
    void emptyCandidatesReturnZeroWithoutCallingMall() {
        PromotionQuote quote = adapter.quote(42L, List.of());

        assertThat(quote.originalAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(quote.payableAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(quote.appliedPromotions()).isEmpty();
        assertThat(quote.observedAt()).isEqualTo(NOW);
        verifyNoInteractions(promotions);
    }

    @Test
    void nullCandidatesReturnZeroWithoutCallingMall() {
        assertThat(adapter.quote(42L, null).payableAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        verifyNoInteractions(promotions);
    }

    @Test
    void nullOrEmptyMallResultReturnsStableUpstreamErrorInsteadOfAFreeBasket() {
        when(promotions.calcCartPromotion(anyList())).thenReturn(null).thenReturn(List.of());

        for (int attempt = 0; attempt < 2; attempt++) {
            assertThatThrownBy(() -> adapter.quote(42L,
                    List.of(new CartCandidate(10L, 11L, 1))))
                    .isInstanceOf(AgentApplicationException.class)
                    .satisfies(error -> assertThat(((AgentApplicationException) error).code())
                            .isEqualTo("INVALID_PROMOTION_RESULT"));
        }
    }

    @Test
    void malformedMallMoneyIsRejectedWithStableUpstreamError() {
        List<CartPromotionItem> malformed = Arrays.asList(
                promotionItem(null, "0", 1, null),
                promotionItem("10", null, 1, null),
                promotionItem("10", "11", 1, null),
                promotionItem("-1", "0", 1, null),
                promotionItem("10", "0", null, null),
                null);

        for (CartPromotionItem item : malformed) {
            when(promotions.calcCartPromotion(anyList())).thenReturn(Arrays.asList(item));
            assertThatThrownBy(() -> adapter.quote(42L,
                    List.of(new CartCandidate(10L, 11L, 1))))
                    .isInstanceOf(AgentApplicationException.class)
                    .satisfies(error -> assertThat(((AgentApplicationException) error).code())
                            .isEqualTo("INVALID_PROMOTION_RESULT"));
        }
    }

    @Test
    void invalidMemberIsRejectedBeforeCallingMall() {
        assertThatThrownBy(() -> adapter.quote(0L, List.of(new CartCandidate(10L, 11L, 1))))
                .isInstanceOf(IllegalArgumentException.class);
        verify(promotions, never()).calcCartPromotion(anyList());
    }

    private static CartPromotionItem promotionItem(String price, String reduction,
                                                   Integer quantity, String message) {
        CartPromotionItem item = new CartPromotionItem();
        item.setPrice(price == null ? null : new BigDecimal(price));
        item.setReduceAmount(reduction == null ? null : new BigDecimal(reduction));
        item.setQuantity(quantity);
        item.setPromotionMessage(message);
        return item;
    }
}
