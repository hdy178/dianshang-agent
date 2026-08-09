package com.macro.mall.agent.api.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.agent.application.ActionConfirmation;
import com.macro.mall.agent.application.AgentConversationService.ConversationDetails;
import com.macro.mall.agent.application.AgentConversationService.ConversationPage;
import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.model.Conversation;
import com.macro.mall.agent.domain.model.PendingAction;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class AgentApiModels {

    public record CreateConversationRequest(@NotBlank @Size(max = 120) String title) {
        @JsonAnySetter public void rejectUnknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown field");
        }
    }

    public record SendAgentMessageRequest(@NotBlank @Size(max = 2000) String content) {
        @JsonAnySetter public void rejectUnknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown field");
        }
    }

    public record PreferenceConsentRequest(
            @NotNull Boolean enabled,
            @Size(max = 20) Set<@Positive Long> brandIds,
            @Size(max = 20) Set<@Positive Long> categoryIds,
            @PositiveOrZero BigDecimal typicalBudget,
            @Size(max = 20) Map<@Size(min = 1, max = 40) String,
                    @Size(min = 1, max = 120) String> attributes) {

        private static final Set<String> ATTRIBUTE_KEYS = Set.of("color", "size", "material",
                "style", "specification");

        @AssertTrue(message = "attributes contain unsupported keys")
        public boolean isAttributesAllowed() {
            return attributes == null || attributes.keySet().stream().allMatch(ATTRIBUTE_KEYS::contains);
        }

        @JsonAnySetter public void rejectUnknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown field");
        }

        public MemberPreferences toPreferences() {
            return new MemberPreferences(brandIds == null ? Set.of() : Set.copyOf(brandIds),
                    categoryIds == null ? Set.of() : Set.copyOf(categoryIds), typicalBudget,
                    attributes == null ? Map.of() : Map.copyOf(attributes));
        }
    }

    public record FeedbackRequest(@NotNull Integer rating, @Size(max = 64) String issueTag,
                                  @Size(max = 500) String comment,
                                  @Size(min = 1, max = 80) String evaluationId) {

        private static final Set<String> TAGS = Set.of("HELPFUL", "INCORRECT", "IRRELEVANT",
                "UNHELPFUL", "UNSAFE", "OTHER");

        @AssertTrue(message = "rating or issueTag is invalid")
        public boolean isAllowed() {
            return rating != null && (rating == -1 || rating == 1)
                    && (issueTag == null || TAGS.contains(issueTag));
        }

        @JsonAnySetter public void rejectUnknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown field");
        }
    }

    public record ConversationResponse(long id, String title, String status, String modelMode,
                                       Instant lastActiveAt, Instant createdAt, Instant updatedAt) {
        public static ConversationResponse from(Conversation value) {
            return new ConversationResponse(value.id(), value.title(), value.status().name(),
                    value.modelMode(), value.lastActiveAt(), value.createdAt(), value.updatedAt());
        }
    }

    public record ConversationPageResponse(List<ConversationResponse> items, int page, int size,
                                           boolean hasNext) {
        public static ConversationPageResponse from(ConversationPage value) {
            return new ConversationPageResponse(value.items().stream()
                    .map(ConversationResponse::from).toList(), value.page(), value.size(),
                    value.hasNext());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MessageResponse(long id, String role, String content, JsonNode structuredContent,
                                  String promptVersion, String model, Integer inputTokens,
                                  Integer outputTokens, Long firstTokenMs, Long totalLatencyMs,
                                  String errorCode, Instant createdAt) {
        static MessageResponse from(AgentMessage value, ObjectMapper json) {
            JsonNode structured = null;
            if (value.structuredContent() != null && !value.structuredContent().isBlank()) {
                try {
                    structured = json.readTree(value.structuredContent());
                } catch (Exception ignored) {
                    structured = null;
                }
            }
            return new MessageResponse(value.id(), value.role().name(), value.content(), structured,
                    value.promptVersion(), value.modelName(), value.inputTokens(),
                    value.outputTokens(), value.firstTokenMs(), value.totalLatencyMs(),
                    value.errorCode(), value.createdAt());
        }
    }

    public record ConversationDetailResponse(long id, String title, String status,
                                             String modelMode, Instant lastActiveAt,
                                             Instant createdAt, Instant updatedAt,
                                             List<MessageResponse> messages) {
        public static ConversationDetailResponse from(ConversationDetails value,
                                                      ObjectMapper json) {
            Conversation conversation = value.conversation();
            return new ConversationDetailResponse(conversation.id(), conversation.title(),
                    conversation.status().name(), conversation.modelMode(),
                    conversation.lastActiveAt(), conversation.createdAt(),
                    conversation.updatedAt(),
                    value.messages().stream().map(message -> MessageResponse.from(message, json))
                            .toList());
        }
    }

    public record ActionConfirmationResponse(long actionId, Long cartItemId, int quantity,
                                             boolean replayed) {
        public static ActionConfirmationResponse from(ActionConfirmation value) {
            return new ActionConfirmationResponse(value.actionId(), value.cartItemId(),
                    value.quantity(), value.replayed());
        }
    }

    public record PendingActionResponse(long pendingActionId, long productId, long skuId,
                                        int quantity, String actionType, String status,
                                        Instant expiresAt) {
        public static PendingActionResponse from(PendingAction value) {
            return new PendingActionResponse(value.id(), value.payload().productId(),
                    value.payload().skuId(), value.payload().quantity(), "ADD_TO_CART",
                    value.status().name(), value.expiresAt());
        }
    }

    public record MemberPreferencesResponse(Set<Long> brandIds, Set<Long> categoryIds,
                                            BigDecimal typicalBudget,
                                            Map<String, String> attributes) {
        public static MemberPreferencesResponse from(MemberPreferences value) {
            return new MemberPreferencesResponse(value.brandIds(), value.categoryIds(),
                    value.typicalBudget(), value.attributes());
        }
    }

    public record PreferenceConsentResponse(boolean enabled, String consentVersion,
                                            MemberPreferencesResponse preferences) {
        public static PreferenceConsentResponse of(boolean enabled, MemberPreferences value) {
            return new PreferenceConsentResponse(enabled, "v1",
                    MemberPreferencesResponse.from(value));
        }
    }

    public record FeedbackResponse(long id, long messageId) {
    }

    public record AgentErrorResponse(String code, String message, String traceId) {
    }

    private AgentApiModels() {
    }
}
