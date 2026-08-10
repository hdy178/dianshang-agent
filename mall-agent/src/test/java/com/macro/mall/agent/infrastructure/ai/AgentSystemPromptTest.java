package com.macro.mall.agent.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AgentSystemPromptTest {

    @Test
    void instructsTheModelToUseZeroBasedSearchAndStopAfterEmptyResults() {
        assertThat(AgentSystemPrompt.TEXT)
                .contains("page 0")
                .contains("zero products")
                .contains("do not repeat");
    }

    @Test
    void requiresCheckoutAndHumanHandoffWritesToWaitForUserConfirmation() {
        assertThat(AgentSystemPrompt.TEXT)
                .contains("queryCart")
                .contains("prepareCheckout")
                .contains("prepareOrder")
                .contains("requestHumanService")
                .contains("explicit user confirmation");
    }
}
