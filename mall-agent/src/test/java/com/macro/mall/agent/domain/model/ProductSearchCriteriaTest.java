package com.macro.mall.agent.domain.model;

import static com.macro.mall.agent.domain.model.ProductModels.ProductSearchCriteria;
import static com.macro.mall.agent.domain.model.ProductModels.ProductSort;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ProductSearchCriteriaTest {

    @Test
    void rejectsInvertedPriceRange() {
        assertThatThrownBy(() -> new ProductSearchCriteria(
                "轻薄本", null, null, new BigDecimal("7000"), new BigDecimal("5000"),
                ProductSort.RELEVANCE, 0, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("minPrice must not exceed maxPrice");
    }
}
