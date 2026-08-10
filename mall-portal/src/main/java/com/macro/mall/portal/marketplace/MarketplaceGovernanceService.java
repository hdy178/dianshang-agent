package com.macro.mall.portal.marketplace;

import static com.macro.mall.portal.merchant.MerchantAuthorization.ShopRole.ADMIN;
import static com.macro.mall.portal.merchant.MerchantAuthorization.ShopRole.CATALOG;
import static com.macro.mall.portal.marketplace.MarketplaceModels.GovernanceStatusView;

import com.macro.mall.portal.merchant.MerchantAuthorization;
import java.time.LocalDateTime;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Coordinates merchant submissions with an explicit platform review decision. */
@Service
public class MarketplaceGovernanceService {

    private final NamedParameterJdbcTemplate jdbc;
    private final MerchantAuthorization authorization;
    private final TransactionTemplate transactions;

    public MarketplaceGovernanceService(DataSource dataSource, MerchantAuthorization authorization) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
        this.authorization = authorization;
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    public GovernanceStatusView submitShopForReview(long shopId) {
        authorization.requireShopRole(shopId, ADMIN);
        return transitionShop(shopId, "PENDING", "SUBMIT", null, authorization.currentMemberId(), false);
    }

    public GovernanceStatusView submitProductForReview(long shopId, long productId) {
        authorization.requireProduct(shopId, productId, CATALOG);
        return transitionProduct(shopId, productId, "REVIEW", "SUBMIT", null, authorization.currentMemberId(), false);
    }

    public GovernanceStatusView reviewShop(long shopId, String decision, String note, long reviewerMemberId) {
        String target = switch (decision) {
            case "APPROVE" -> "ACTIVE";
            case "REJECT" -> "PENDING";
            case "SUSPEND" -> "SUSPENDED";
            default -> throw invalidDecision();
        };
        return transitionShop(shopId, target, decision, note, reviewerMemberId, true);
    }

    public GovernanceStatusView reviewProduct(long productId, String decision, String note, long reviewerMemberId) {
        Map<String, Object> ownership = jdbc.queryForMap(
                "SELECT shop_id FROM mms_product_ownership WHERE product_id=:productId",
                Map.of("productId", productId));
        long shopId = ((Number) ownership.get("shop_id")).longValue();
        String target = switch (decision) {
            case "APPROVE" -> "PUBLISHED";
            case "REJECT" -> "DRAFT";
            case "OFFLINE" -> "SUSPENDED";
            default -> throw invalidDecision();
        };
        return transitionProduct(shopId, productId, target, decision, note, reviewerMemberId, true);
    }

    private GovernanceStatusView transitionShop(
            long shopId, String target, String action, String note, long actorMemberId, boolean reviewerAction) {
        return transactions.execute(status -> {
            String previous = jdbc.queryForObject(
                    "SELECT status FROM mms_shop WHERE id=:shopId FOR UPDATE", Map.of("shopId", shopId), String.class);
            if (previous == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND");
            }
            if (!validShopTransition(previous, target, reviewerAction)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "SHOP_REVIEW_TRANSITION_INVALID");
            }
            jdbc.update("UPDATE mms_shop SET status=:target,version=version+1 WHERE id=:shopId",
                    Map.of("target", target, "shopId", shopId));
            jdbc.update("""
                    INSERT INTO mms_shop_audit (shop_id,action,previous_status,current_status,reviewer_member_id,review_note)
                    VALUES (:shopId,:action,:previous,:target,:actor,:note)
                    """, parameters(shopId, null, action, previous, target, actorMemberId, note));
            return new GovernanceStatusView(shopId, null, previous, target, action, note, LocalDateTime.now());
        });
    }

    private GovernanceStatusView transitionProduct(
            long shopId, long productId, String target, String action, String note, long actorMemberId, boolean reviewerAction) {
        return transactions.execute(status -> {
            String previous = jdbc.queryForObject("""
                    SELECT listing_status FROM mms_product_ownership
                    WHERE shop_id=:shopId AND product_id=:productId FOR UPDATE
                    """, Map.of("shopId", shopId, "productId", productId), String.class);
            if (previous == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND");
            }
            if (!validProductTransition(previous, target, reviewerAction)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "PRODUCT_REVIEW_TRANSITION_INVALID");
            }
            jdbc.update("UPDATE mms_product_ownership SET listing_status=:target WHERE product_id=:productId",
                    Map.of("target", target, "productId", productId));
            jdbc.update("UPDATE pms_product SET publish_status=:published WHERE id=:productId",
                    Map.of("published", "PUBLISHED".equals(target) ? 1 : 0, "productId", productId));
            jdbc.update("""
                    INSERT INTO mms_product_audit (product_id,shop_id,action,previous_status,current_status,reviewer_member_id,review_note)
                    VALUES (:productId,:shopId,:action,:previous,:target,:actor,:note)
                    """, parameters(shopId, productId, action, previous, target, actorMemberId, note));
            return new GovernanceStatusView(shopId, productId, previous, target, action, note, LocalDateTime.now());
        });
    }

    private boolean validShopTransition(String previous, String target, boolean reviewerAction) {
        return reviewerAction
                ? "PENDING".equals(previous) && ("ACTIVE".equals(target) || "PENDING".equals(target))
                        || "ACTIVE".equals(previous) && "SUSPENDED".equals(target)
                : ("PENDING".equals(previous) || "SUSPENDED".equals(previous)) && "PENDING".equals(target);
    }

    private boolean validProductTransition(String previous, String target, boolean reviewerAction) {
        return reviewerAction
                ? "REVIEW".equals(previous) && ("PUBLISHED".equals(target) || "DRAFT".equals(target))
                        || "PUBLISHED".equals(previous) && "SUSPENDED".equals(target)
                : ("DRAFT".equals(previous) || "SUSPENDED".equals(previous)) && "REVIEW".equals(target);
    }

    private ResponseStatusException invalidDecision() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "REVIEW_DECISION_INVALID");
    }

    private MapSqlParameterSource parameters(
            long shopId, Long productId, String action, String previous, String target, long actor, String note) {
        return new MapSqlParameterSource()
                .addValue("shopId", shopId)
                .addValue("productId", productId)
                .addValue("action", action)
                .addValue("previous", previous)
                .addValue("target", target)
                .addValue("actor", actor)
                .addValue("note", note);
    }
}
