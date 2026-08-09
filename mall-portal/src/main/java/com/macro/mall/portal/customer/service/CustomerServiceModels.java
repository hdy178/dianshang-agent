package com.macro.mall.portal.customer.service;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public final class CustomerServiceModels {

    private CustomerServiceModels() {
    }

    public record ConversationRequest(
            @NotBlank @Pattern(regexp = "SHOP|PRODUCT|ORDER|AFTER_SALE|AGENT") String sourceType,
            @NotNull @Positive Long sourceId,
            @NotBlank @Pattern(regexp = "WEB|APP|AGENT|PHONE") String channel,
            @NotBlank @Size(max = 200) String subject,
            @Size(max = 2000) String agentSummary,
            @NotBlank @Size(max = 4000) String initialMessage) {
    }

    public record ConversationView(
            long id,
            long shopId,
            long memberId,
            String shopName,
            String sourceType,
            Long sourceId,
            String channel,
            String status,
            int priority,
            String subject,
            String agentSummary,
            LocalDateTime queuedAt,
            LocalDateTime acceptedAt,
            LocalDateTime closedAt,
            LocalDateTime updatedAt) {
    }

    public record MessageRequest(
            @NotBlank @Pattern(regexp = "TEXT|IMAGE|PRODUCT|ORDER|SYSTEM") String contentType,
            @NotBlank @Size(max = 4000) String content,
            @Size(max = 500) String attachmentUrl,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9._:-]{8,80}") String clientMessageId) {
    }

    public record MessageView(
            long id,
            long conversationId,
            String senderType,
            Long senderMemberId,
            String contentType,
            String content,
            String attachmentUrl,
            String clientMessageId,
            LocalDateTime createdAt) {
    }

    public record TransferRequest(
            @NotNull @Positive Long targetStaffId,
            @NotBlank @Size(max = 500) String reason) {
    }

    public record CloseRequest(@NotBlank @Size(max = 500) String reason) {
    }

    public record OfflineTicketView(
            long id,
            long conversationId,
            long shopId,
            String status,
            LocalDateTime promisedReplyAt,
            LocalDateTime createdAt) {
    }
}
