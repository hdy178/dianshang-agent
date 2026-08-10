package com.macro.mall.portal.agent;

import com.macro.mall.agent.domain.port.CheckoutPort;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.CheckoutRequest;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceService;
import com.macro.mall.portal.service.UmsMemberService;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class PortalCheckoutAdapter implements CheckoutPort {
    private static final Pattern PREVIEW_TOKEN = Pattern.compile("checkout-(\\d+)");

    private final JdbcTemplate jdbc;
    private final UmsMemberService members;
    private final ConsumerCommerceService commerce;
    private final PortalAgentPendingActionService actions;
    private final Clock clock;

    public PortalCheckoutAdapter(DataSource dataSource, UmsMemberService members,
                                 ConsumerCommerceService commerce,
                                 PortalAgentPendingActionService actions, Clock clock) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.members = members;
        this.commerce = commerce;
        this.actions = actions;
        this.clock = clock;
    }

    @Override
    public CartSnapshot queryCart(long memberId) {
        requireOwner(memberId);
        List<CartLine> items = jdbc.query("""
                select c.id,c.product_id,c.product_sku_id,po.shop_id,sh.name shop_name,
                       c.product_name,c.product_pic,c.price,c.quantity
                from oms_cart_item c
                join mms_product_ownership po on po.product_id=c.product_id
                join mms_shop sh on sh.id=po.shop_id
                where c.member_id=? and c.delete_status=0 order by po.shop_id,c.id
                """, (rs, rowNum) -> {
            BigDecimal price = rs.getBigDecimal("price");
            int quantity = rs.getInt("quantity");
            return new CartLine(rs.getLong("id"), rs.getLong("product_id"),
                    rs.getLong("product_sku_id"), rs.getLong("shop_id"),
                    rs.getString("shop_name"), rs.getString("product_name"),
                    rs.getString("product_pic"), price, quantity,
                    price.multiply(BigDecimal.valueOf(quantity)));
        }, memberId);
        BigDecimal total = items.stream().map(CartLine::subtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartSnapshot(List.copyOf(items), total);
    }

    @Override
    public CheckoutPreview preview(long memberId, PreviewRequest request) {
        requireOwner(memberId);
        var checkout = commerce.prepareCheckout(new CheckoutRequest(
                request.cartItemIds(), request.addressId(), request.couponId(),
                request.paymentMethod()));
        List<ShopPreview> shops = checkout.shops().stream().map(shop -> new ShopPreview(
                shop.shopId(), shop.shopName(), shop.subtotal(),
                shop.items().stream().map(item -> new CartLine(
                        item.cartItemId(), item.productId(), item.skuId(), shop.shopId(),
                        shop.shopName(), item.productName(), item.productPic(), item.unitPrice(),
                        item.quantity(), item.subtotal())).toList())).toList();
        return new CheckoutPreview("checkout-" + checkout.checkoutId(), request.addressId(),
                checkout.payableAmount(), shops, clock.instant().plusSeconds(600));
    }

    @Override
    public PendingWrite prepareOrder(long conversationId, long memberId, String previewToken,
                                     String idempotencyKey) {
        requireOwner(memberId);
        Matcher matcher = PREVIEW_TOKEN.matcher(previewToken == null ? "" : previewToken);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("INVALID_CHECKOUT_PREVIEW");
        }
        long checkoutId = Long.parseLong(matcher.group(1));
        Integer owned = jdbc.queryForObject("""
                select count(*) from ec_checkout
                where id=? and member_id=? and status='PREPARED' and created_at>?
                """, Integer.class, checkoutId, memberId,
                java.time.LocalDateTime.now(clock).minusMinutes(10));
        if (owned == null || owned != 1) {
            throw new AccessDeniedException("CHECKOUT_PREVIEW_ACCESS_DENIED");
        }
        return actions.prepare(conversationId, memberId, "CREATE_ORDER",
                Map.of("checkoutId", checkoutId), idempotencyKey);
    }

    private void requireOwner(long memberId) {
        var current = members.getCurrentMember();
        if (current == null || current.getId() == null || current.getId() != memberId) {
            throw new AccessDeniedException("CHECKOUT_OWNER_MISMATCH");
        }
    }
}
