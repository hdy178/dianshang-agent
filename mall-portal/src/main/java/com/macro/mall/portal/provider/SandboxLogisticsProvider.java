package com.macro.mall.portal.provider;

import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.ShipmentView;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SandboxLogisticsProvider {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public SandboxLogisticsProvider(DataSource dataSource, Clock clock) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.clock = clock;
    }

    public ShipmentView dispatch(long memberId, long orderId, String idempotencyKey) {
        requireKey(idempotencyKey);
        return transactions.execute(status -> {
            Long replay = receipt(memberId, "DISPATCH", idempotencyKey);
            if (replay != null) {
                return shipment(orderId, memberId);
            }
            List<OrderRow> rows = jdbc.query("select id,member_id,status from oms_order where id=? for update",
                    (rs, rowNum) -> new OrderRow(rs.getLong("id"), rs.getLong("member_id"), rs.getInt("status")),
                    orderId);
            if (rows.isEmpty()) {
                throw new IllegalArgumentException("ORDER_NOT_FOUND");
            }
            OrderRow order = rows.get(0);
            if (order.memberId() != memberId) {
                throw new AccessDeniedException("ORDER_ACCESS_DENIED");
            }
            if (order.status() != 1) {
                throw new IllegalStateException("ORDER_NOT_READY_TO_SHIP");
            }
            LocalDateTime now = LocalDateTime.now(clock);
            String tracking = "SBOX" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase();
            jdbc.update("""
                    insert into ec_shipment(order_id,provider,tracking_number,status,shipped_at)
                    values(?,'SANDBOX',?,'SHIPPED',?)
                    """, orderId, tracking, now);
            jdbc.update("""
                    update oms_order set status=2,delivery_company='Sandbox Express',delivery_sn=?,delivery_time=?,modify_time=?
                    where id=?
                    """, tracking, now, now, orderId);
            jdbc.update("update mms_order_shop set fulfillment_status='SHIPPED' where order_id=?", orderId);
            saveReceipt(memberId, "DISPATCH", idempotencyKey, orderId);
            return new ShipmentView(orderId, tracking, "SHIPPED");
        });
    }

    private ShipmentView shipment(long orderId, long memberId) {
        List<ShipmentView> rows = jdbc.query("""
                select s.order_id,s.tracking_number,s.status from ec_shipment s
                join oms_order o on o.id=s.order_id where s.order_id=? and o.member_id=?
                """, (rs, rowNum) -> new ShipmentView(
                rs.getLong("order_id"), rs.getString("tracking_number"), rs.getString("status")),
                orderId, memberId);
        if (rows.isEmpty()) {
            throw new IllegalStateException("SHIPMENT_RECEIPT_MISSING");
        }
        return rows.get(0);
    }

    private Long receipt(long memberId, String type, String key) {
        List<Long> ids = jdbc.query("""
                select resource_id from ec_action_receipt
                where member_id=? and action_type=? and idempotency_key=?
                """, (rs, rowNum) -> rs.getLong(1), memberId, type, key);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private void saveReceipt(long memberId, String type, String key, long resourceId) {
        jdbc.update("""
                insert into ec_action_receipt(member_id,action_type,idempotency_key,resource_type,resource_id)
                values(?,?,?,'ORDER',?)
                """, memberId, type, key, resourceId);
    }

    private static void requireKey(String value) {
        if (value == null || value.isBlank() || value.length() > 100) {
            throw new IllegalArgumentException("INVALID_IDEMPOTENCY_KEY");
        }
    }

    private record OrderRow(long id, long memberId, int status) {
    }
}
