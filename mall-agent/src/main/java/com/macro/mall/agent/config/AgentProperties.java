package com.macro.mall.agent.config;

import java.time.Duration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("mall.agent")
@Validated
public record AgentProperties(
        @DefaultValue("qwen-plus") @NotBlank String model,
        @Min(1) @Max(5) int maxToolCalls,
        @NotNull Duration turnTimeout,
        @NotNull Duration toolTimeout,
        @NotNull Duration pendingActionTtl,
        @Min(1) int conversationRetentionDays,
        boolean mockEnabled) {
}
