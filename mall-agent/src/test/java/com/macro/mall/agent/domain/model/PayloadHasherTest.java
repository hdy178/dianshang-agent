package com.macro.mall.agent.domain.model;

import static com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PayloadHasherTest {

    @Test
    void hashesEqualPayloadsEquallyAndQuantityChangesDifferently() {
        String first = PayloadHasher.sha256(new CartActionPayload(100L, 101L, 1));
        String same = PayloadHasher.sha256(new CartActionPayload(100L, 101L, 1));
        String changed = PayloadHasher.sha256(new CartActionPayload(100L, 101L, 2));

        assertThat(first).matches("[0-9a-f]{64}");
        assertThat(first).isEqualTo(same);
        assertThat(first).isNotEqualTo(changed);
    }
}
