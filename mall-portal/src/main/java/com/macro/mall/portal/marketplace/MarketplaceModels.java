package com.macro.mall.portal.marketplace;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public final class MarketplaceModels {

    private MarketplaceModels() {
    }

    public record ReviewDecisionRequest(
            @NotBlank @Pattern(regexp = "APPROVE|REJECT|SUSPEND|OFFLINE") String decision,
            @Size(max = 500) String note) {
    }

    public record GovernanceStatusView(
            long shopId,
            Long productId,
            String previousStatus,
            String currentStatus,
            String action,
            String reviewNote,
            LocalDateTime occurredAt) {
    }
}
