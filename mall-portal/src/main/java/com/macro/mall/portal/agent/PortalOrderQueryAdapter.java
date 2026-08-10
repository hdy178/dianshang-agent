package com.macro.mall.portal.agent;

import com.macro.mall.agent.domain.port.OrderQueryPort;
import com.macro.mall.portal.service.UmsMemberService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class PortalOrderQueryAdapter implements OrderQueryPort {
    private final JdbcTemplate jdbc;
    private final UmsMemberService members;

    public PortalOrderQueryAdapter(DataSource dataSource, UmsMemberService members) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.members = members;
    }

    @Override
    public List<OrderSummary> findOwned(long memberId, String status, int limit) {
        requireOwner(memberId);
        String statusFilter = "ALL".equals(status) ? "" : " and mos.fulfillment_status=?";
        List<Object> parameters = new ArrayList<>(List.of(memberId));
        if (!statusFilter.isEmpty()) {
            parameters.add(status);
        }
        parameters.add(limit);
        List<OrderRow> rows = jdbc.query("""
                select o.id,o.order_sn,mos.shop_id,sh.name shop_name,o.pay_amount,
                       mos.fulfillment_status,o.create_time
                from oms_order o join mms_order_shop mos on mos.order_id=o.id
                join mms_shop sh on sh.id=mos.shop_id
                where o.member_id=? and o.delete_status=0
                """ + statusFilter + " order by o.create_time desc,o.id desc limit ?",
                (rs, rowNum) -> new OrderRow(rs.getLong("id"), rs.getString("order_sn"),
                        rs.getLong("shop_id"), rs.getString("shop_name"),
                        rs.getBigDecimal("pay_amount"), rs.getString("fulfillment_status"),
                        rs.getTimestamp("create_time").toInstant()),
                parameters.toArray());
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> ids = rows.stream().map(OrderRow::orderId).toList();
        String placeholders = String.join(",", ids.stream().map(id -> "?").toList());
        Map<Long, List<OrderItem>> items = new LinkedHashMap<>();
        jdbc.query("""
                select id,order_id,product_id,product_name,product_pic,product_price,product_quantity
                from oms_order_item where order_id in (
                """ + placeholders + ") order by order_id,id", rs -> {
            items.computeIfAbsent(rs.getLong("order_id"), ignored -> new ArrayList<>()).add(
                    new OrderItem(rs.getLong("id"), rs.getLong("product_id"),
                            rs.getString("product_name"), rs.getString("product_pic"),
                            rs.getBigDecimal("product_price"), rs.getInt("product_quantity")));
        }, ids.toArray());
        return rows.stream().map(row -> new OrderSummary(
                row.orderId(), row.orderSn(), row.shopId(), row.shopName(), row.amount(),
                row.status(), row.createdAt(), List.copyOf(items.getOrDefault(
                row.orderId(), List.of())))).toList();
    }

    private void requireOwner(long memberId) {
        var current = members.getCurrentMember();
        if (current == null || current.getId() == null || current.getId() != memberId) {
            throw new AccessDeniedException("ORDER_OWNER_MISMATCH");
        }
    }

    private record OrderRow(long orderId, String orderSn, long shopId, String shopName,
                            java.math.BigDecimal amount, String status, java.time.Instant createdAt) {
    }
}
