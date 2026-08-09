package com.macro.mall.portal.merchant;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.service.UmsMemberService;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class MerchantAuthorization {

    public enum ShopRole {
        OWNER,
        ADMIN,
        CATALOG,
        ORDER,
        FINANCE,
        CUSTOMER_SERVICE;

        boolean allows(ShopRole required) {
            return this == OWNER || this == ADMIN && required != OWNER || this == required;
        }
    }

    private final UmsMemberService memberService;
    private final NamedParameterJdbcTemplate jdbc;

    public MerchantAuthorization(UmsMemberService memberService, DataSource dataSource) {
        this.memberService = memberService;
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    public long currentMemberId() {
        UmsMember member;
        try {
            member = memberService.getCurrentMember();
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "MEMBER_AUTHENTICATION_REQUIRED", exception);
        }
        if (member == null || member.getId() == null || !Integer.valueOf(1).equals(member.getStatus())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "MEMBER_AUTHENTICATION_REQUIRED");
        }
        return member.getId();
    }

    public long requireShopRole(long shopId, ShopRole required) {
        return requireShopRole(currentMemberId(), shopId, required);
    }

    public long requireShopRole(long memberId, long shopId, ShopRole required) {
        List<String> roles = jdbc.queryForList(
                """
                SELECT role
                FROM mms_shop_staff
                WHERE member_id = :memberId AND shop_id = :shopId AND status = 'ENABLED'
                """,
                new MapSqlParameterSource("memberId", memberId).addValue("shopId", shopId),
                String.class);
        boolean allowed = roles.stream()
                .map(ShopRole::valueOf)
                .anyMatch(role -> role.allows(required));
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SHOP_ACCESS_DENIED");
        }
        return shopId;
    }

    public long requireProduct(long shopId, long productId, ShopRole required) {
        requireShopRole(shopId, required);
        return requireOwnedResource(
                "SELECT COUNT(*) FROM mms_product_ownership WHERE shop_id=:shopId AND product_id=:resourceId",
                shopId,
                productId);
    }

    public long requireSku(long shopId, long skuId, ShopRole required) {
        requireShopRole(shopId, required);
        return requireOwnedResource(
                """
                SELECT COUNT(*)
                FROM pms_sku_stock sku
                JOIN mms_product_ownership ownership ON ownership.product_id=sku.product_id
                WHERE ownership.shop_id=:shopId AND sku.id=:resourceId
                """,
                shopId,
                skuId);
    }

    public long requireOrder(long shopId, long orderId, ShopRole required) {
        requireShopRole(shopId, required);
        return requireOwnedResource(
                "SELECT COUNT(*) FROM mms_order_shop WHERE shop_id=:shopId AND order_id=:resourceId",
                shopId,
                orderId);
    }

    private long requireOwnedResource(String sql, long shopId, long resourceId) {
        Map<String, Long> parameters = Map.of("shopId", shopId, "resourceId", resourceId);
        Long count = jdbc.queryForObject(sql, parameters, Long.class);
        if (count == null || count != 1L) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SHOP_ACCESS_DENIED");
        }
        return resourceId;
    }
}
