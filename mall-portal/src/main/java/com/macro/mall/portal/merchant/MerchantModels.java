package com.macro.mall.portal.merchant;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public final class MerchantModels {

    private MerchantModels() {
    }

    public record ApplicationRequest(
            @NotBlank @Size(max = 100) String legalName,
            @NotBlank @Size(max = 160) String companyName,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9]{8,64}") String registrationNo,
            @NotBlank @Pattern(regexp = "[0-9+ -]{7,32}") String contactPhone) {
    }

    public record ApplicationView(
            long id,
            String legalName,
            String companyName,
            String registrationNo,
            String contactPhone,
            String status,
            String reviewNote,
            LocalDateTime submittedAt,
            LocalDateTime reviewedAt) {
    }

    public record ShopView(
            long id,
            String name,
            String shopCode,
            String logoUrl,
            String bannerUrl,
            String description,
            String status,
            String role,
            BigDecimal rating) {
    }

    public record StaffRequest(
            @NotNull @Positive Long memberId,
            @NotBlank @Pattern(regexp = "ADMIN|CATALOG|ORDER|FINANCE|CUSTOMER_SERVICE") String role,
            @NotBlank @Size(max = 80) String displayName,
            @Positive Integer maxConversations) {
    }

    public record StaffView(
            long id,
            long memberId,
            String username,
            String displayName,
            String role,
            String status,
            int maxConversations) {
    }

    public record ProductCreateRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 64) String merchantSku,
            @NotBlank @Size(max = 255) String imageUrl,
            @Size(max = 255) String subTitle,
            @Size(max = 2000) String description,
            @NotNull @DecimalMin("0.01") BigDecimal price,
            @NotNull @DecimalMin("0.01") BigDecimal originalPrice,
            @NotNull @Positive Integer stock,
            @NotNull @Positive Integer lowStock,
            @NotNull @Positive Long brandId,
            @NotNull @Positive Long categoryId,
            @Size(max = 255) String keywords) {
    }

    public record ProductView(
            long id,
            long shopId,
            String name,
            String merchantSku,
            String imageUrl,
            String subTitle,
            BigDecimal price,
            BigDecimal originalPrice,
            int stock,
            int lowStock,
            long skuId,
            String listingStatus,
            int publishStatus,
            LocalDateTime updatedAt) {
    }

    public record PublicationRequest(
            @NotBlank @Pattern(regexp = "DRAFT|REVIEW|PUBLISHED|SUSPENDED|ARCHIVED") String listingStatus) {
    }

    public record InventoryAdjustmentRequest(
            @NotNull Integer quantityDelta,
            @NotBlank @Size(max = 80) String reason,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9._:-]{8,80}") String idempotencyKey) {
    }

    public record InventoryAdjustmentView(
            long shopId,
            long productId,
            long skuId,
            int quantityAfter,
            String reason,
            String idempotencyKey) {
    }

    public record OrderView(
            long orderId,
            String orderSn,
            String memberUsername,
            BigDecimal payAmount,
            String fulfillmentStatus,
            String receiverName,
            String receiverPhone,
            String deliveryCompany,
            String deliverySn,
            LocalDateTime createdAt) {
    }

    public record OrderStatusRequest(
            @NotBlank @Pattern(regexp = "PAID|PICKING|SHIPPED|COMPLETED|CANCELLED|AFTER_SALE") String fulfillmentStatus,
            @Size(max = 500) String merchantNote,
            @Size(max = 64) String deliveryCompany,
            @Size(max = 64) String deliverySn) {
    }

    public record StatementView(
            long id,
            String statementNo,
            LocalDate periodStart,
            LocalDate periodEnd,
            BigDecimal grossAmount,
            BigDecimal commissionAmount,
            BigDecimal refundAmount,
            BigDecimal settlementAmount,
            String status) {
    }
}
