package com.macro.mall.agent.domain.model;

import static com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import static com.macro.mall.agent.domain.model.CommerceModels.CartCandidate;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CartModelsTest {

    @Test
    void rejectsCartCandidateQuantitiesOutsideOneToFive() {
        assertThatThrownBy(() -> new CartCandidate(100L, 101L, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid cart candidate");
        assertThatThrownBy(() -> new CartCandidate(100L, 101L, 6))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid cart candidate");
    }

    @Test
    void rejectsCartActionQuantitiesOutsideOneToFive() {
        assertThatThrownBy(() -> new CartActionPayload(100L, 101L, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid cart action");
        assertThatThrownBy(() -> new CartActionPayload(100L, 101L, 6))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid cart action");
    }
}
