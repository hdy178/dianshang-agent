package com.macro.mall.portal.merchant;

import static com.macro.mall.portal.merchant.MerchantAuthorization.ShopRole.ADMIN;
import static com.macro.mall.portal.merchant.MerchantAuthorization.ShopRole.CATALOG;
import static com.macro.mall.portal.merchant.MerchantAuthorization.ShopRole.FINANCE;
import static com.macro.mall.portal.merchant.MerchantAuthorization.ShopRole.ORDER;
import static com.macro.mall.portal.merchant.MerchantModels.*;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MerchantService {

    private static final Set<String> LISTING_STATUSES = Set.of("DRAFT", "REVIEW", "PUBLISHED", "SUSPENDED", "ARCHIVED");
    private static final Set<String> ORDER_STATUSES = Set.of("PAID", "PICKING", "SHIPPED", "COMPLETED", "CANCELLED", "AFTER_SALE");

    private final NamedParameterJdbcTemplate jdbc;
    private final MerchantAuthorization authorization;
    private final TransactionTemplate transactions;

    public MerchantService(DataSource dataSource, MerchantAuthorization authorization) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
        this.authorization = authorization;
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    public ApplicationView submitApplication(ApplicationRequest request) {
        long memberId = authorization.currentMemberId();
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.getJdbcOperations().update(applicationInsert(memberId, request), keys);
        return application(keys.getKey().longValue(), memberId);
    }

    public List<ApplicationView> applications() {
        long memberId = authorization.currentMemberId();
        return jdbc.query(
                """
                SELECT id, legal_name, company_name, registration_no, contact_phone, status,
                       review_note, submitted_at, reviewed_at
                FROM mms_merchant_application
                WHERE applicant_member_id=:memberId
                ORDER BY submitted_at DESC
                """,
                Map.of("memberId", memberId),
                (row, index) -> new ApplicationView(
                        row.getLong("id"), row.getString("legal_name"), row.getString("company_name"),
                        row.getString("registration_no"), row.getString("contact_phone"), row.getString("status"),
                        row.getString("review_note"), row.getObject("submitted_at", LocalDateTime.class),
                        row.getObject("reviewed_at", LocalDateTime.class)));
    }

    public List<ShopView> shops() {
        long memberId = authorization.currentMemberId();
        return jdbc.query(
                """
                SELECT shop.id, shop.name, shop.shop_code, shop.logo_url, shop.banner_url,
                       shop.description, shop.status, staff.role, shop.rating
                FROM mms_shop shop
                JOIN mms_shop_staff staff ON staff.shop_id=shop.id
                WHERE staff.member_id=:memberId AND staff.status='ENABLED'
                ORDER BY shop.id
                """,
                Map.of("memberId", memberId),
                (row, index) -> new ShopView(
                        row.getLong("id"), row.getString("name"), row.getString("shop_code"),
                        row.getString("logo_url"), row.getString("banner_url"), row.getString("description"),
                        row.getString("status"), row.getString("role"), row.getBigDecimal("rating")));
    }

    public List<StaffView> staff(long shopId) {
        authorization.requireShopRole(shopId, ADMIN);
        return jdbc.query(
                """
                SELECT staff.id, staff.member_id, member.username, staff.display_name, staff.role,
                       staff.status, staff.max_conversations
                FROM mms_shop_staff staff
                JOIN ums_member member ON member.id=staff.member_id
                WHERE staff.shop_id=:shopId
                ORDER BY staff.id
                """,
                Map.of("shopId", shopId),
                (row, index) -> new StaffView(
                        row.getLong("id"), row.getLong("member_id"), row.getString("username"),
                        row.getString("display_name"), row.getString("role"), row.getString("status"),
                        row.getInt("max_conversations")));
    }

    public StaffView addStaff(long shopId, StaffRequest request) {
        authorization.requireShopRole(shopId, ADMIN);
        int maxConversations = request.maxConversations() == null ? 8 : request.maxConversations();
        jdbc.update(
                """
                INSERT INTO mms_shop_staff (shop_id, member_id, role, display_name, status, max_conversations)
                VALUES (:shopId, :memberId, :role, :displayName, 'ENABLED', :maxConversations)
                ON DUPLICATE KEY UPDATE role=:role, display_name=:displayName,
                    status='ENABLED', max_conversations=:maxConversations
                """,
                new MapSqlParameterSource()
                        .addValue("shopId", shopId)
                        .addValue("memberId", request.memberId())
                        .addValue("role", request.role())
                        .addValue("displayName", request.displayName())
                        .addValue("maxConversations", maxConversations));
        return jdbc.queryForObject(
                """
                SELECT staff.id, staff.member_id, member.username, staff.display_name, staff.role,
                       staff.status, staff.max_conversations
                FROM mms_shop_staff staff JOIN ums_member member ON member.id=staff.member_id
                WHERE staff.shop_id=:shopId AND staff.member_id=:memberId
                """,
                Map.of("shopId", shopId, "memberId", request.memberId()),
                (row, index) -> new StaffView(
                        row.getLong("id"), row.getLong("member_id"), row.getString("username"),
                        row.getString("display_name"), row.getString("role"), row.getString("status"),
                        row.getInt("max_conversations")));
    }

    public List<ProductView> products(long shopId) {
        authorization.requireShopRole(shopId, CATALOG);
        return queryProducts(
                "WHERE ownership.shop_id=:shopId ORDER BY product.sort DESC, product.id",
                Map.of("shopId", shopId));
    }

    public ProductView createProduct(long shopId, ProductCreateRequest request) {
        authorization.requireShopRole(shopId, CATALOG);
        if (!(request.imageUrl().startsWith("/local/products/") || request.imageUrl().startsWith("https://"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PRODUCT_IMAGE_URL_INVALID");
        }
        return transactions.execute(status -> {
            String productSn = "SHOP-" + shopId + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
            KeyHolder productKey = new GeneratedKeyHolder();
            jdbc.getJdbcOperations().update(productInsert(request, productSn), productKey);
            long productId = productKey.getKey().longValue();
            KeyHolder skuKey = new GeneratedKeyHolder();
            jdbc.getJdbcOperations().update(skuInsert(productId, request, productSn), skuKey);
            long skuId = skuKey.getKey().longValue();
            MapSqlParameterSource ownership = new MapSqlParameterSource()
                    .addValue("productId", productId)
                    .addValue("shopId", shopId)
                    .addValue("merchantSku", request.merchantSku());
            jdbc.update(
                    "INSERT INTO mms_product_ownership (product_id,shop_id,merchant_sku,listing_status) VALUES (:productId,:shopId,:merchantSku,'DRAFT')",
                    ownership);
            jdbc.update(
                    """
                    INSERT INTO mms_inventory_ledger
                        (shop_id,product_id,sku_id,change_type,quantity_delta,quantity_after,reference_type,reference_id,idempotency_key)
                    VALUES (:shopId,:productId,:skuId,'INITIAL',:stock,:stock,'PRODUCT_CREATE',:merchantSku,:idempotencyKey)
                    """,
                    ownership.addValue("skuId", skuId)
                            .addValue("stock", request.stock())
                            .addValue("idempotencyKey", "product-create-" + productId));
            return product(shopId, productId);
        });
    }

    public ProductView updatePublication(long shopId, long productId, PublicationRequest request) {
        authorization.requireProduct(shopId, productId, CATALOG);
        if (!LISTING_STATUSES.contains(request.listingStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LISTING_STATUS_INVALID");
        }
        if ("PUBLISHED".equals(request.listingStatus()) || "REVIEW".equals(request.listingStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "PRODUCT_REVIEW_REQUIRED");
        }
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    "UPDATE mms_product_ownership SET listing_status=:status WHERE shop_id=:shopId AND product_id=:productId",
                    Map.of("status", request.listingStatus(), "shopId", shopId, "productId", productId));
            jdbc.update(
                    "UPDATE pms_product SET publish_status=:published WHERE id=:productId",
                    Map.of("published", "PUBLISHED".equals(request.listingStatus()) ? 1 : 0, "productId", productId));
        });
        return product(shopId, productId);
    }

    public InventoryAdjustmentView adjustInventory(long shopId, long skuId, InventoryAdjustmentRequest request) {
        authorization.requireSku(shopId, skuId, CATALOG);
        if (request.quantityDelta() == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVENTORY_DELTA_MUST_NOT_BE_ZERO");
        }
        try {
            return transactions.execute(status -> {
                InventoryAdjustmentView existing = existingAdjustment(shopId, request.idempotencyKey());
                if (existing != null) {
                    return existing;
                }
                Map<String, Object> sku = jdbc.queryForMap(
                        "SELECT product_id, stock FROM pms_sku_stock WHERE id=:skuId FOR UPDATE",
                        Map.of("skuId", skuId));
                long productId = ((Number) sku.get("product_id")).longValue();
                int quantityAfter = ((Number) sku.get("stock")).intValue() + request.quantityDelta();
                if (quantityAfter < 0) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK");
                }
                MapSqlParameterSource parameters = new MapSqlParameterSource()
                        .addValue("shopId", shopId)
                        .addValue("productId", productId)
                        .addValue("skuId", skuId)
                        .addValue("delta", request.quantityDelta())
                        .addValue("quantityAfter", quantityAfter)
                        .addValue("reason", request.reason())
                        .addValue("idempotencyKey", request.idempotencyKey());
                jdbc.update("UPDATE pms_sku_stock SET stock=:quantityAfter WHERE id=:skuId", parameters);
                jdbc.update(
                        "UPDATE pms_product SET stock=(SELECT SUM(stock) FROM pms_sku_stock WHERE product_id=:productId) WHERE id=:productId",
                        parameters);
                jdbc.update(
                        """
                        INSERT INTO mms_inventory_ledger
                            (shop_id,product_id,sku_id,change_type,quantity_delta,quantity_after,reference_type,reference_id,idempotency_key)
                        VALUES (:shopId,:productId,:skuId,'ADJUST',:delta,:quantityAfter,'MANUAL',:reason,:idempotencyKey)
                        """,
                        parameters);
                return new InventoryAdjustmentView(
                        shopId, productId, skuId, quantityAfter, request.reason(), request.idempotencyKey());
            });
        } catch (DuplicateKeyException exception) {
            InventoryAdjustmentView winner = existingAdjustment(shopId, request.idempotencyKey());
            if (winner != null) {
                return winner;
            }
            throw exception;
        }
    }

    public List<OrderView> orders(long shopId) {
        authorization.requireShopRole(shopId, ORDER);
        return jdbc.query(
                """
                SELECT orders.id, orders.order_sn, orders.member_username, orders.pay_amount,
                       ownership.fulfillment_status, orders.receiver_name, orders.receiver_phone,
                       orders.delivery_company, orders.delivery_sn, orders.create_time
                FROM mms_order_shop ownership
                JOIN oms_order orders ON orders.id=ownership.order_id
                WHERE ownership.shop_id=:shopId
                ORDER BY orders.create_time DESC, orders.id DESC
                """,
                Map.of("shopId", shopId),
                (row, index) -> new OrderView(
                        row.getLong("id"), row.getString("order_sn"), row.getString("member_username"),
                        row.getBigDecimal("pay_amount"), row.getString("fulfillment_status"),
                        row.getString("receiver_name"), row.getString("receiver_phone"),
                        row.getString("delivery_company"), row.getString("delivery_sn"),
                        row.getObject("create_time", LocalDateTime.class)));
    }

    public OrderView updateOrderStatus(long shopId, long orderId, OrderStatusRequest request) {
        authorization.requireOrder(shopId, orderId, ORDER);
        if (!ORDER_STATUSES.contains(request.fulfillmentStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ORDER_STATUS_INVALID");
        }
        transactions.executeWithoutResult(status -> {
            MapSqlParameterSource parameters = new MapSqlParameterSource()
                    .addValue("shopId", shopId)
                    .addValue("orderId", orderId)
                    .addValue("status", request.fulfillmentStatus())
                    .addValue("merchantNote", request.merchantNote())
                    .addValue("deliveryCompany", request.deliveryCompany())
                    .addValue("deliverySn", request.deliverySn())
                    .addValue("legacyStatus", legacyOrderStatus(request.fulfillmentStatus()));
            jdbc.update(
                    "UPDATE mms_order_shop SET fulfillment_status=:status,merchant_note=:merchantNote,version=version+1 WHERE shop_id=:shopId AND order_id=:orderId",
                    parameters);
            jdbc.update(
                    "UPDATE oms_order SET status=:legacyStatus,delivery_company=COALESCE(:deliveryCompany,delivery_company),delivery_sn=COALESCE(:deliverySn,delivery_sn),modify_time=NOW() WHERE id=:orderId",
                    parameters);
        });
        return orders(shopId).stream()
                .filter(order -> order.orderId() == orderId)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND"));
    }

    public List<StatementView> statements(long shopId) {
        authorization.requireShopRole(shopId, FINANCE);
        return jdbc.query(
                """
                SELECT id, statement_no, period_start, period_end, gross_amount,
                       commission_amount, refund_amount, settlement_amount, status
                FROM mms_statement
                WHERE shop_id=:shopId
                ORDER BY period_start DESC, id DESC
                """,
                Map.of("shopId", shopId),
                (row, index) -> new StatementView(
                        row.getLong("id"), row.getString("statement_no"), row.getDate("period_start").toLocalDate(),
                        row.getDate("period_end").toLocalDate(), row.getBigDecimal("gross_amount"),
                        row.getBigDecimal("commission_amount"), row.getBigDecimal("refund_amount"),
                        row.getBigDecimal("settlement_amount"), row.getString("status")));
    }

    private ApplicationView application(long id, long memberId) {
        return jdbc.queryForObject(
                """
                SELECT id, legal_name, company_name, registration_no, contact_phone, status,
                       review_note, submitted_at, reviewed_at
                FROM mms_merchant_application WHERE id=:id AND applicant_member_id=:memberId
                """,
                Map.of("id", id, "memberId", memberId),
                (row, index) -> new ApplicationView(
                        row.getLong("id"), row.getString("legal_name"), row.getString("company_name"),
                        row.getString("registration_no"), row.getString("contact_phone"), row.getString("status"),
                        row.getString("review_note"), row.getObject("submitted_at", LocalDateTime.class),
                        row.getObject("reviewed_at", LocalDateTime.class)));
    }

    private ProductView product(long shopId, long productId) {
        List<ProductView> products = queryProducts(
                "WHERE ownership.shop_id=:shopId AND product.id=:productId",
                Map.of("shopId", shopId, "productId", productId));
        if (products.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND");
        }
        return products.get(0);
    }

    private List<ProductView> queryProducts(String whereClause, Map<String, ?> parameters) {
        return jdbc.query(
                """
                SELECT product.id, ownership.shop_id, product.name, ownership.merchant_sku,
                       product.pic, product.sub_title, product.price, product.original_price,
                       product.stock, product.low_stock, sku.id AS sku_id,
                       ownership.listing_status, product.publish_status, ownership.updated_at
                FROM mms_product_ownership ownership
                JOIN pms_product product ON product.id=ownership.product_id
                JOIN pms_sku_stock sku ON sku.product_id=product.id
                """ + whereClause,
                parameters,
                (row, index) -> new ProductView(
                        row.getLong("id"), row.getLong("shop_id"), row.getString("name"),
                        row.getString("merchant_sku"), row.getString("pic"), row.getString("sub_title"),
                        row.getBigDecimal("price"), row.getBigDecimal("original_price"), row.getInt("stock"),
                        row.getInt("low_stock"), row.getLong("sku_id"), row.getString("listing_status"),
                        row.getInt("publish_status"), row.getObject("updated_at", LocalDateTime.class)));
    }

    private InventoryAdjustmentView existingAdjustment(long shopId, String idempotencyKey) {
        List<InventoryAdjustmentView> rows = jdbc.query(
                """
                SELECT shop_id, product_id, sku_id, quantity_after, reference_id, idempotency_key
                FROM mms_inventory_ledger WHERE shop_id=:shopId AND idempotency_key=:idempotencyKey
                """,
                Map.of("shopId", shopId, "idempotencyKey", idempotencyKey),
                (row, index) -> new InventoryAdjustmentView(
                        row.getLong("shop_id"), row.getLong("product_id"), row.getLong("sku_id"),
                        row.getInt("quantity_after"), row.getString("reference_id"), row.getString("idempotency_key")));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private PreparedStatementCreator applicationInsert(long memberId, ApplicationRequest request) {
        return connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                    INSERT INTO mms_merchant_application
                        (applicant_member_id,legal_name,company_name,registration_no,contact_phone,status)
                    VALUES (?,?,?,?,?,'SUBMITTED')
                    """,
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, memberId);
            statement.setString(2, request.legalName());
            statement.setString(3, request.companyName());
            statement.setString(4, request.registrationNo());
            statement.setString(5, request.contactPhone());
            return statement;
        };
    }

    private PreparedStatementCreator productInsert(ProductCreateRequest request, String productSn) {
        return connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                    INSERT INTO pms_product
                        (brand_id,product_category_id,name,pic,product_sn,delete_status,publish_status,new_status,
                         recommand_status,verify_status,sort,sale,price,promotion_price,sub_title,description,
                         original_price,stock,low_stock,unit,preview_status,service_ids,keywords,album_pics,
                         detail_title,detail_desc,detail_html,detail_mobile_html,promotion_type)
                    VALUES (?,?,?,?,?,0,0,1,0,0,0,0,?,?,?, ?,?,?,?,'件',0,'1,2,3',?,?, ?,?, ?,?,0)
                    """,
                    Statement.RETURN_GENERATED_KEYS);
            int index = 1;
            statement.setLong(index++, request.brandId());
            statement.setLong(index++, request.categoryId());
            statement.setString(index++, request.name());
            statement.setString(index++, request.imageUrl());
            statement.setString(index++, productSn);
            statement.setBigDecimal(index++, request.price());
            statement.setBigDecimal(index++, request.price());
            statement.setString(index++, request.subTitle());
            statement.setString(index++, request.description());
            statement.setBigDecimal(index++, request.originalPrice());
            statement.setInt(index++, request.stock());
            statement.setInt(index++, request.lowStock());
            statement.setString(index++, request.keywords());
            statement.setString(index++, request.imageUrl());
            statement.setString(index++, request.name());
            statement.setString(index++, request.description());
            statement.setString(index++, "<p>" + safeHtmlText(request.description()) + "</p>");
            statement.setString(index, "<p>" + safeHtmlText(request.description()) + "</p>");
            return statement;
        };
    }

    private PreparedStatementCreator skuInsert(long productId, ProductCreateRequest request, String productSn) {
        return connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                    INSERT INTO pms_sku_stock
                        (product_id,sku_code,price,stock,low_stock,pic,sale,promotion_price,lock_stock,sp_data)
                    VALUES (?,?,?,?,?,?,0,?,0,'[{"key":"规格","value":"标准版"}]')
                    """,
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, productId);
            statement.setString(2, "SKU-" + productSn);
            statement.setBigDecimal(3, request.price());
            statement.setInt(4, request.stock());
            statement.setInt(5, request.lowStock());
            statement.setString(6, request.imageUrl());
            statement.setBigDecimal(7, request.price());
            return statement;
        };
    }

    private static int legacyOrderStatus(String status) {
        return switch (status) {
            case "PAID", "PICKING" -> 1;
            case "SHIPPED" -> 2;
            case "COMPLETED" -> 3;
            case "CANCELLED" -> 4;
            case "AFTER_SALE" -> 3;
            default -> 0;
        };
    }

    private static String safeHtmlText(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
