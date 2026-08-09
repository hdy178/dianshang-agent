package com.macro.mall.portal.provider;

import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.PaymentView;
import java.math.BigDecimal;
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
public class SandboxPaymentProvider {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public SandboxPaymentProvider(DataSource dataSource, Clock clock) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.clock = clock;
    }

    public PaymentView pay(long memberId, long checkoutId, String idempotencyKey) {
        requireKey(idempotencyKey);
        return transactions.execute(status -> {
            Long replay = receipt(memberId, "PAY", idempotencyKey);
            if (replay != null) {
                return payment(checkoutId, memberId);
            }

            List<CheckoutPaymentRow> rows = jdbc.query("""
                    select id, member_id, payable_amount, status
                    from ec_checkout where id=? for update
                    """, (rs, rowNum) -> new CheckoutPaymentRow(
                    rs.getLong("id"), rs.getLong("member_id"),
                    rs.getBigDecimal("payable_amount"), rs.getString("status")), checkoutId);
            if (rows.isEmpty()) {
                throw new IllegalArgumentException("CHECKOUT_NOT_FOUND");
            }
            CheckoutPaymentRow checkout = rows.get(0);
            if (checkout.memberId() != memberId) {
                throw new AccessDeniedException("CHECKOUT_ACCESS_DENIED");
            }
            if (!"ORDERED".equals(checkout.status())) {
                throw new IllegalStateException("CHECKOUT_NOT_PAYABLE");
            }

            List<StockRow> stock = jdbc.query("""
                    select ci.sku_id, sum(ci.quantity) quantity
                    from ec_checkout_item ci where ci.checkout_id=? group by ci.sku_id
                    """, (rs, rowNum) -> new StockRow(rs.getLong("sku_id"), rs.getInt("quantity")), checkoutId);
            for (StockRow item : stock) {
                int changed = jdbc.update("""
                        update pms_sku_stock
                        set stock=stock-?, lock_stock=lock_stock-?
                        where id=? and stock>=? and lock_stock>=?
                        """, item.quantity(), item.quantity(), item.skuId(), item.quantity(), item.quantity());
                if (changed != 1) {
                    throw new IllegalStateException("RESERVED_STOCK_MISMATCH");
                }
            }

            LocalDateTime now = LocalDateTime.now(clock);
            String transactionNo = "SBOXPAY" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase();
            jdbc.update("""
                    insert into ec_payment(checkout_id,provider,provider_transaction_no,amount,status,paid_at)
                    values(?, 'SANDBOX', ?, ?, 'PAID', ?)
                    """, checkoutId, transactionNo, checkout.amount(), now);
            jdbc.update("update ec_checkout set status='PAID' where id=?", checkoutId);
            jdbc.update("""
                    update oms_order o join mms_order_shop mos on mos.order_id=o.id
                    set o.status=1, o.pay_type=2, o.payment_time=?, o.modify_time=?,
                        mos.fulfillment_status='PAID'
                    where mos.parent_checkout_no=(select checkout_no from ec_checkout where id=?)
                    """, now, now, checkoutId);
            saveReceipt(memberId, "PAY", idempotencyKey, "CHECKOUT", checkoutId);
            return new PaymentView(checkoutId, transactionNo, checkout.amount(), "PAID");
        });
    }

    private PaymentView payment(long checkoutId, long memberId) {
        List<PaymentView> rows = jdbc.query("""
                select p.checkout_id,p.provider_transaction_no,p.amount,p.status
                from ec_payment p join ec_checkout c on c.id=p.checkout_id
                where p.checkout_id=? and c.member_id=?
                """, (rs, rowNum) -> new PaymentView(
                rs.getLong("checkout_id"), rs.getString("provider_transaction_no"),
                rs.getBigDecimal("amount"), rs.getString("status")), checkoutId, memberId);
        if (rows.isEmpty()) {
            throw new IllegalStateException("PAYMENT_RECEIPT_MISSING");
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

    private void saveReceipt(long memberId, String type, String key, String resourceType, long resourceId) {
        jdbc.update("""
                insert into ec_action_receipt(member_id,action_type,idempotency_key,resource_type,resource_id)
                values(?,?,?,?,?)
                """, memberId, type, key, resourceType, resourceId);
    }

    private static void requireKey(String value) {
        if (value == null || value.isBlank() || value.length() > 100) {
            throw new IllegalArgumentException("INVALID_IDEMPOTENCY_KEY");
        }
    }

    private record CheckoutPaymentRow(long id, long memberId, BigDecimal amount, String status) {
    }

    private record StockRow(long skuId, int quantity) {
    }
}
