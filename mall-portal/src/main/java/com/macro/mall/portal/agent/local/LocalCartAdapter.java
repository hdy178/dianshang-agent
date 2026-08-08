package com.macro.mall.portal.agent.local;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import com.macro.mall.agent.domain.model.ConfirmedCartAction;
import com.macro.mall.agent.domain.port.CartPort;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class LocalCartAdapter implements CartPort {

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:-]{1,80}");
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final CurrentMemberPort currentMember;
    private final LocalProductCatalogAdapter catalog;
    private final Clock clock;

    public LocalCartAdapter(DataSource source, PlatformTransactionManager transactionManager,
                            CurrentMemberPort currentMember, LocalProductCatalogAdapter catalog,
                            Clock clock) {
        this.jdbc = new NamedParameterJdbcTemplate(source);
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setTimeout(5);
        this.currentMember = java.util.Objects.requireNonNull(currentMember, "currentMember");
        this.catalog = java.util.Objects.requireNonNull(catalog, "catalog");
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public CartMutationResult add(ConfirmedCartAction action) {
        if (action == null || action.memberId() < 1 || action.payload() == null
                || action.idempotencyKey() == null || !KEY.matcher(action.idempotencyKey()).matches()) {
            throw AgentApplicationException.badRequest("INVALID_CART_ACTION");
        }
        if (currentMember.requireMemberId() != action.memberId()) {
            throw AgentApplicationException.unauthorized("CART_OWNER_MISMATCH");
        }
        catalog.requireProduct(action.payload().productId(), action.payload().skuId());
        String hash = hash(action.payload());
        try {
            return transactions.execute(status -> executeWinner(action, hash));
        } catch (DuplicateReceipt duplicate) {
            return replay(action, hash);
        } catch (AgentApplicationException failure) {
            throw failure;
        } catch (DataAccessException failure) {
            throw AgentApplicationException.serviceUnavailable("CART_RECEIPT_UNAVAILABLE");
        }
    }

    private CartMutationResult executeWinner(ConfirmedCartAction action, String hash) {
        try {
            jdbc.update("INSERT INTO ai_cart_execution(member_id,idempotency_key,payload_hash,status,created_at) "
                            + "VALUES(:member,:key,:hash,'RESERVED',:now)",
                    Map.of("member", action.memberId(), "key", action.idempotencyKey(),
                            "hash", hash, "now", clock.instant()));
        } catch (DataAccessException failure) {
            if (isDuplicate(failure)) throw new DuplicateReceipt();
            throw failure;
        }
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        MapSqlParameterSource row = new MapSqlParameterSource()
                .addValue("member", action.memberId())
                .addValue("product", action.payload().productId())
                .addValue("sku", action.payload().skuId())
                .addValue("quantity", action.payload().quantity())
                .addValue("now", clock.instant());
        int inserted = jdbc.update("INSERT INTO local_cart_item(member_id,product_id,sku_id,quantity,created_at) "
                        + "VALUES(:member,:product,:sku,:quantity,:now)", row, keys,
                new String[]{"id"});
        Number key = keys.getKey();
        if (inserted != 1 || key == null) throw AgentApplicationException.badGateway("CART_ADD_FAILED");
        long cartItemId = key.longValue();
        int completed = jdbc.update("UPDATE ai_cart_execution SET status='COMPLETED',cart_item_id=:cartId,"
                        + "result_quantity=:quantity,completed_at=:now WHERE member_id=:member "
                        + "AND idempotency_key=:key AND status='RESERVED'",
                Map.of("cartId", cartItemId, "quantity", action.payload().quantity(),
                        "now", clock.instant(), "member", action.memberId(),
                        "key", action.idempotencyKey()));
        if (completed != 1) throw AgentApplicationException.serviceUnavailable("CART_RECEIPT_UNAVAILABLE");
        return new CartMutationResult(cartItemId, action.payload().quantity(), false);
    }

    private CartMutationResult replay(ConfirmedCartAction action, String expectedHash) {
        Receipt receipt = transactions.execute(status -> jdbc.queryForObject(
                "SELECT payload_hash,status,cart_item_id,result_quantity FROM ai_cart_execution "
                        + "WHERE member_id=:member AND idempotency_key=:key FOR UPDATE",
                Map.of("member", action.memberId(), "key", action.idempotencyKey()),
                (rs, row) -> new Receipt(rs.getString(1), rs.getString(2),
                        rs.getObject(3, Long.class), rs.getObject(4, Integer.class))));
        if (receipt == null || !MessageDigest.isEqual(expectedHash.getBytes(StandardCharsets.US_ASCII),
                receipt.payloadHash().getBytes(StandardCharsets.US_ASCII))) {
            throw AgentApplicationException.conflict("CART_IDEMPOTENCY_CONFLICT");
        }
        if (!"COMPLETED".equals(receipt.status()) || receipt.cartItemId() == null
                || receipt.quantity() == null) {
            throw AgentApplicationException.serviceUnavailable("CART_RECEIPT_INCOMPLETE");
        }
        return new CartMutationResult(receipt.cartItemId(), receipt.quantity(), true);
    }

    private static String hash(CartActionPayload payload) {
        try {
            String canonical = payload.productId() + ":" + payload.skuId() + ":" + payload.quantity();
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private static boolean isDuplicate(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql
                    && (sql.getErrorCode() == 1062 || "23505".equals(sql.getSQLState()))) return true;
        }
        return false;
    }

    private record Receipt(String payloadHash, String status, Long cartItemId, Integer quantity) { }

    private static final class DuplicateReceipt extends RuntimeException {
        private DuplicateReceipt() { super("duplicate receipt", null, false, false); }
    }
}
