package com.macro.mall.portal.agent;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import com.macro.mall.agent.domain.model.ConfirmedCartAction;
import com.macro.mall.agent.domain.port.CartPort;
import com.macro.mall.model.OmsCartItem;
import com.macro.mall.model.PmsSkuStock;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.domain.CartProduct;
import com.macro.mall.portal.service.OmsCartItemService;
import com.macro.mall.portal.service.UmsMemberService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Instant;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.context.annotation.Profile;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@Profile("!local")
public class PortalCartAdapter implements CartPort {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{1,80}");
    private static final String RESERVED = "RESERVED";
    private static final String COMPLETED = "COMPLETED";
    private final OmsCartItemService carts;
    private final UmsMemberService members;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public PortalCartAdapter(OmsCartItemService carts, UmsMemberService members,
                             DataSource dataSource,
                             PlatformTransactionManager transactionManager) {
        this(carts, members, dataSource, transactionManager, Clock.systemUTC());
    }

    @Autowired
    public PortalCartAdapter(OmsCartItemService carts, UmsMemberService members,
                             DataSource dataSource,
                             PlatformTransactionManager transactionManager, Clock clock) {
        this.carts = carts;
        this.members = members;
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setTimeout(5);
        this.clock = clock;
    }

    @Override
    public CartMutationResult add(ConfirmedCartAction action) {
        if (action == null || action.memberId() < 1 || action.payload() == null
                || action.idempotencyKey() == null
                || !IDEMPOTENCY_KEY.matcher(action.idempotencyKey()).matches()) {
            throw AgentApplicationException.badRequest("INVALID_CART_ACTION");
        }
        requireOwner(action.memberId());
        String hash = payloadHash(action.payload());
        try {
            return transactions.execute(status -> executeWinner(action, hash));
        } catch (ReceiptReservationDuplicate duplicate) {
            return replay(action, hash);
        } catch (DataAccessException failure) {
            throw AgentApplicationException.serviceUnavailable("CART_RECEIPT_UNAVAILABLE");
        } catch (AgentApplicationException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw AgentApplicationException.badGateway("CART_ADD_FAILED");
        }
    }

    private CartMutationResult executeWinner(ConfirmedCartAction action, String hash) {
        try {
            jdbc.update("INSERT INTO ai_cart_execution(member_id,idempotency_key,payload_hash,status,"
                            + "created_at) VALUES(:member,:key,:hash,:status,:created)",
                    Map.of("member", action.memberId(), "key", action.idempotencyKey(),
                            "hash", hash, "status", RESERVED, "created", clock.instant()));
        } catch (DataAccessException reservationFailure) {
            if (isDuplicate(reservationFailure)) {
                throw new ReceiptReservationDuplicate();
            }
            throw reservationFailure;
        }
        validateAuthoritativeAvailability(action.memberId(), action.payload());
        OmsCartItem item = new OmsCartItem();
        item.setMemberId(action.memberId());
        item.setProductId(action.payload().productId());
        item.setProductSkuId(action.payload().skuId());
        item.setQuantity(action.payload().quantity());
        int affected;
        try {
            affected = carts.add(item);
        } catch (RuntimeException cartFailure) {
            throw AgentApplicationException.badGateway("CART_ADD_FAILED");
        }
        if (affected != 1) {
            throw AgentApplicationException.badGateway("CART_ADD_FAILED");
        }
        java.util.HashMap<String, Object> completion = new java.util.HashMap<>();
        completion.put("completed", COMPLETED);
        completion.put("cartId", item.getId());
        completion.put("quantity", action.payload().quantity());
        completion.put("completedAt", clock.instant());
        completion.put("member", action.memberId());
        completion.put("key", action.idempotencyKey());
        completion.put("reserved", RESERVED);
        int updated = jdbc.update("UPDATE ai_cart_execution SET status=:completed,"
                        + "cart_item_id=:cartId,result_quantity=:quantity,completed_at=:completedAt "
                        + "WHERE member_id=:member AND idempotency_key=:key AND status=:reserved",
                completion);
        if (updated != 1) {
            throw AgentApplicationException.serviceUnavailable("CART_RECEIPT_UNAVAILABLE");
        }
        return new CartMutationResult(item.getId(), action.payload().quantity(), false);
    }

    private void validateAuthoritativeAvailability(long memberId, CartActionPayload payload) {
        CartProduct product = carts.getCartProduct(payload.productId());
        if (product == null || !Objects.equals(product.getId(), payload.productId())
                || !Integer.valueOf(1).equals(product.getPublishStatus())
                || !Integer.valueOf(0).equals(product.getDeleteStatus())) {
            throw AgentApplicationException.conflict("CART_PRODUCT_UNAVAILABLE");
        }
        PmsSkuStock sku = product.getSkuStockList() == null ? null
                : product.getSkuStockList().stream()
                        .filter(candidate -> Objects.equals(candidate.getId(), payload.skuId())
                                && Objects.equals(candidate.getProductId(), payload.productId()))
                        .findFirst().orElse(null);
        if (sku == null) {
            throw AgentApplicationException.conflict("CART_SKU_UNAVAILABLE");
        }
        int stock = sku.getStock() == null ? 0 : sku.getStock();
        int locked = sku.getLockStock() == null ? 0 : sku.getLockStock();
        java.util.List<OmsCartItem> existingItems = carts.list(memberId);
        long existingQuantity = existingItems == null ? 0L : existingItems.stream()
                .filter(Objects::nonNull)
                .filter(item -> Objects.equals(item.getProductId(), payload.productId())
                        && Objects.equals(item.getProductSkuId(), payload.skuId()))
                .map(OmsCartItem::getQuantity)
                .filter(Objects::nonNull)
                .mapToLong(quantity -> Math.max(0, quantity))
                .sum();
        if ((long) stock - locked < existingQuantity + payload.quantity()) {
            throw AgentApplicationException.conflict("CART_STOCK_UNAVAILABLE");
        }
    }

    private CartMutationResult replay(ConfirmedCartAction action, String expectedHash) {
        Receipt receipt;
        try {
            receipt = transactions.execute(status -> jdbc.queryForObject(
                    "SELECT payload_hash,status,cart_item_id,result_quantity "
                            + "FROM ai_cart_execution WHERE member_id=:member AND idempotency_key=:key",
                    Map.of("member", action.memberId(), "key", action.idempotencyKey()),
                    (rs, row) -> new Receipt(rs.getString("payload_hash"), rs.getString("status"),
                            rs.getObject("cart_item_id", Long.class),
                            rs.getObject("result_quantity", Integer.class))));
        } catch (DataAccessException failure) {
            throw AgentApplicationException.serviceUnavailable("CART_RECEIPT_UNAVAILABLE");
        }
        if (receipt == null || !MessageDigest.isEqual(expectedHash.getBytes(StandardCharsets.US_ASCII),
                receipt.payloadHash().getBytes(StandardCharsets.US_ASCII))) {
            throw AgentApplicationException.conflict("CART_IDEMPOTENCY_CONFLICT");
        }
        if (!COMPLETED.equals(receipt.status()) || receipt.quantity() == null) {
            throw AgentApplicationException.serviceUnavailable("CART_RECEIPT_INCOMPLETE");
        }
        return new CartMutationResult(receipt.cartItemId(), receipt.quantity(), true);
    }

    private void requireOwner(long owner) {
        UmsMember current = members.getCurrentMember();
        if (current == null || current.getId() == null || current.getId() != owner) {
            throw AgentApplicationException.unauthorized("CART_OWNER_MISMATCH");
        }
    }

    private static String payloadHash(CartActionPayload payload) {
        String canonical = payload.productId() + ":" + payload.skuId() + ":" + payload.quantity();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private static boolean isDuplicate(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql
                    && (sql.getErrorCode() == 1062 || "23505".equals(sql.getSQLState()))) {
                return true;
            }
        }
        return false;
    }

    private record Receipt(String payloadHash, String status, Long cartItemId, Integer quantity) {
    }

    private static final class ReceiptReservationDuplicate extends RuntimeException {
        private ReceiptReservationDuplicate() {
            super("Receipt reservation already exists", null, false, false);
        }
    }
}
