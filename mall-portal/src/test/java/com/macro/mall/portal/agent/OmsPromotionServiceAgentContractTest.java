package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.domain.model.CommerceModels.CartCandidate;
import com.macro.mall.agent.domain.model.CommerceModels.PromotionQuote;
import com.macro.mall.model.PmsProductFullReduction;
import com.macro.mall.model.PmsProductLadder;
import com.macro.mall.model.PmsSkuStock;
import com.macro.mall.portal.dao.PortalProductDao;
import com.macro.mall.portal.domain.PromotionProduct;
import com.macro.mall.portal.service.impl.OmsPromotionServiceImpl;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class OmsPromotionServiceAgentContractTest {

    private static final Instant NOW = Instant.parse("2026-08-09T08:00:00Z");

    @Mock
    private PortalProductDao products;

    private OmsPromotionServiceImpl mallPromotions;
    private PortalPromotionAdapter adapter;

    @BeforeEach
    void setUp() {
        mallPromotions = new OmsPromotionServiceImpl();
        ReflectionTestUtils.setField(mallPromotions, "portalProductDao", products);
        adapter = new PortalPromotionAdapter(mallPromotions, () -> NOW);
    }

    @Test
    void noPromotionUsesAuthoritativeSkuPrice() {
        PromotionProduct product = product(0, sku("100.00"));
        when(products.getPromotionProductList(anyList())).thenReturn(List.of(product));

        PromotionQuote quote = adapter.quote(42L, List.of(new CartCandidate(10L, 11L, 2)));

        assertThat(quote.originalAmount()).isEqualByComparingTo("200.00");
        assertThat(quote.payableAmount()).isEqualByComparingTo("200.00");
    }

    @Test
    void ladderPromotionUsesAuthoritativeSkuPriceWithoutDoubleApplyingQuantity() {
        PromotionProduct product = product(3, sku("100.00"));
        PmsProductLadder ladder = new PmsProductLadder();
        ladder.setCount(2);
        ladder.setDiscount(new BigDecimal("0.80"));
        product.setProductLadderList(new ArrayList<>(List.of(ladder)));
        when(products.getPromotionProductList(anyList())).thenReturn(List.of(product));

        PromotionQuote quote = adapter.quote(42L, List.of(new CartCandidate(10L, 11L, 2)));

        assertThat(quote.originalAmount()).isEqualByComparingTo("200.00");
        assertThat(quote.payableAmount()).isEqualByComparingTo("160.00");
    }

    @Test
    void fullReductionUsesAuthoritativeSkuPriceWithoutChangingMallMath() {
        PromotionProduct product = product(4, sku("100.00"));
        PmsProductFullReduction reduction = new PmsProductFullReduction();
        reduction.setFullPrice(new BigDecimal("200.00"));
        reduction.setReducePrice(new BigDecimal("30.00"));
        product.setProductFullReductionList(new ArrayList<>(List.of(reduction)));
        when(products.getPromotionProductList(anyList())).thenReturn(List.of(product));

        PromotionQuote quote = adapter.quote(42L, List.of(new CartCandidate(10L, 11L, 2)));

        assertThat(quote.originalAmount()).isEqualByComparingTo("200.00");
        assertThat(quote.payableAmount()).isEqualByComparingTo("170.00");
    }

    @Test
    void missingSkuFailsWithStableServiceContract() {
        PromotionProduct product = product(0, sku("100.00"));
        when(products.getPromotionProductList(anyList())).thenReturn(List.of(product));

        assertThatThrownBy(() -> adapter.quote(42L,
                List.of(new CartCandidate(10L, 99L, 1))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("PROMOTION_SKU_NOT_FOUND");
    }

    @Test
    void nullSkuPriceFailsWithStableServiceContract() {
        PromotionProduct product = product(0, sku(null));
        when(products.getPromotionProductList(anyList())).thenReturn(List.of(product));

        assertThatThrownBy(() -> adapter.quote(42L,
                List.of(new CartCandidate(10L, 11L, 1))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("PROMOTION_SKU_PRICE_MISSING");
    }

    private static PromotionProduct product(int promotionType, PmsSkuStock sku) {
        PromotionProduct product = new PromotionProduct();
        product.setId(10L);
        product.setPromotionType(promotionType);
        product.setSkuStockList(List.of(sku));
        product.setProductLadderList(List.of());
        product.setProductFullReductionList(List.of());
        return product;
    }

    private static PmsSkuStock sku(String price) {
        PmsSkuStock sku = new PmsSkuStock();
        sku.setId(11L);
        sku.setPrice(price == null ? null : new BigDecimal(price));
        sku.setStock(10);
        sku.setLockStock(1);
        return sku;
    }
}
