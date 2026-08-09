package com.macro.mall.portal.enterprise.consumer;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.AddCartRequest;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.CartItemView;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.CheckoutItem;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.CheckoutRequest;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.CheckoutView;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.ChildOrder;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.OrderCreation;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.OrderStatusView;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.PaymentView;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.ReturnRequest;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.ReturnView;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.ShipmentView;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.ShopCheckout;
import com.macro.mall.portal.provider.SandboxLogisticsProvider;
import com.macro.mall.portal.provider.SandboxPaymentProvider;
import com.macro.mall.portal.service.UmsMemberService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ConsumerCommerceService {
    private static final DateTimeFormatter ORDER_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final TransactionTemplate transactions;
    private final UmsMemberService members;
    private final SandboxPaymentProvider payments;
    private final SandboxLogisticsProvider logistics;
    private final Clock clock;

    public ConsumerCommerceService(DataSource dataSource,
                                   UmsMemberService members,
                                   SandboxPaymentProvider payments,
                                   SandboxLogisticsProvider logistics,
                                   Clock clock) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.namedJdbc = new NamedParameterJdbcTemplate(dataSource);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.members = members;
        this.payments = payments;
        this.logistics = logistics;
        this.clock = clock;
    }

    public CartItemView addToCart(AddCartRequest request) {
        requireKey(request.idempotencyKey());
        if (request.quantity() < 1 || request.quantity() > 99) {
            throw new IllegalArgumentException("INVALID_QUANTITY");
        }
        long memberId = currentMember().getId();
        return transactions.execute(status -> {
            Long replay = receipt(memberId, "ADD_CART", request.idempotencyKey());
            if (replay != null) {
                return cartItem(replay, memberId);
            }
            List<ProductRow> products = jdbc.query("""
                    select p.id product_id,p.name,p.pic,s.id sku_id,s.sku_code,
                           coalesce(s.promotion_price,s.price,p.price) price,s.stock,s.lock_stock,
                           po.shop_id,p.product_category_id,p.brand_name,p.product_sn
                    from pms_product p
                    join pms_sku_stock s on s.product_id=p.id
                    join mms_product_ownership po on po.product_id=p.id
                    join mms_shop sh on sh.id=po.shop_id
                    where p.id=? and s.id=? and p.publish_status=1 and p.delete_status=0
                      and po.listing_status='PUBLISHED' and sh.status='ACTIVE'
                    """, (rs, rowNum) -> new ProductRow(
                    rs.getLong("product_id"), rs.getLong("sku_id"), rs.getLong("shop_id"),
                    rs.getString("name"), rs.getString("pic"), rs.getString("sku_code"),
                    rs.getBigDecimal("price"), rs.getInt("stock"), rs.getInt("lock_stock"),
                    rs.getLong("product_category_id"), rs.getString("brand_name"), rs.getString("product_sn")),
                    request.productId(), request.skuId());
            if (products.isEmpty()) {
                throw new IllegalArgumentException("PRODUCT_SKU_NOT_AVAILABLE");
            }
            ProductRow product = products.get(0);
            if (product.stock() - product.lockStock() < request.quantity()) {
                throw new IllegalStateException("INSUFFICIENT_STOCK");
            }
            GeneratedKeyHolder key = new GeneratedKeyHolder();
            MapSqlParameterSource parameters = new MapSqlParameterSource()
                    .addValue("productId", product.productId())
                    .addValue("skuId", product.skuId())
                    .addValue("memberId", memberId)
                    .addValue("quantity", request.quantity())
                    .addValue("price", product.price())
                    .addValue("pic", product.pic())
                    .addValue("name", product.name())
                    .addValue("skuCode", product.skuCode())
                    .addValue("nickname", currentMember().getNickname())
                    .addValue("categoryId", product.categoryId())
                    .addValue("brand", product.brand())
                    .addValue("productSn", product.productSn())
                    .addValue("created", LocalDateTime.now(clock));
            namedJdbc.update("""
                    insert into oms_cart_item(
                        product_id,product_sku_id,member_id,quantity,price,product_pic,product_name,
                        product_sku_code,member_nickname,create_date,delete_status,product_category_id,
                        product_brand,product_sn)
                    values(:productId,:skuId,:memberId,:quantity,:price,:pic,:name,:skuCode,:nickname,
                           :created,0,:categoryId,:brand,:productSn)
                    """, parameters, key, new String[]{"id"});
            long cartItemId = requiredKey(key);
            saveReceipt(memberId, "ADD_CART", request.idempotencyKey(), "CART_ITEM", cartItemId);
            return new CartItemView(cartItemId, product.productId(), product.skuId(), product.shopId(),
                    product.name(), product.pic(), product.price(), request.quantity());
        });
    }

    public CheckoutView prepareCheckout(CheckoutRequest request) {
        long memberId = currentMember().getId();
        validateCheckoutRequest(request);
        return transactions.execute(status -> {
            Integer addresses = jdbc.queryForObject("""
                    select count(*) from ums_member_receive_address where id=? and member_id=?
                    """, Integer.class, request.addressId(), memberId);
            if (addresses == null || addresses != 1) {
                throw new AccessDeniedException("ADDRESS_ACCESS_DENIED");
            }
            List<CartSnapshot> items = selectedCartItems(memberId, request.cartItemIds(), false);
            if (items.size() != request.cartItemIds().stream().distinct().count()) {
                throw new IllegalArgumentException("CART_SELECTION_INVALID");
            }
            for (CartSnapshot item : items) {
                if (item.stock() - item.lockStock() < item.quantity()) {
                    throw new IllegalStateException("INSUFFICIENT_STOCK");
                }
            }
            BigDecimal total = items.stream().map(CartSnapshot::subtotal)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            String checkoutNo = "EC" + ORDER_TIME.format(LocalDateTime.now(clock))
                    + randomToken(10);
            GeneratedKeyHolder key = new GeneratedKeyHolder();
            MapSqlParameterSource parameters = new MapSqlParameterSource()
                    .addValue("checkoutNo", checkoutNo)
                    .addValue("memberId", memberId)
                    .addValue("addressId", request.addressId())
                    .addValue("couponId", request.couponId())
                    .addValue("payment", request.paymentMethod().toUpperCase())
                    .addValue("total", total);
            namedJdbc.update("""
                    insert into ec_checkout(checkout_no,member_id,address_id,coupon_id,payment_method,status,total_amount,payable_amount)
                    values(:checkoutNo,:memberId,:addressId,:couponId,:payment,'PREPARED',:total,:total)
                    """, parameters, key, new String[]{"id"});
            long checkoutId = requiredKey(key);
            for (CartSnapshot item : items) {
                jdbc.update("""
                        insert into ec_checkout_item(
                            checkout_id,cart_item_id,shop_id,product_id,sku_id,quantity,unit_price,
                            product_name,product_pic,sku_code)
                        values(?,?,?,?,?,?,?,?,?,?)
                        """, checkoutId, item.cartItemId(), item.shopId(), item.productId(), item.skuId(),
                        item.quantity(), item.price(), item.productName(), item.productPic(), item.skuCode());
            }
            return checkout(checkoutId, memberId);
        });
    }

    public OrderCreation createOrders(long checkoutId, String idempotencyKey) {
        requireKey(idempotencyKey);
        UmsMember member = currentMember();
        return transactions.execute(status -> {
            Long replay = receipt(member.getId(), "CREATE_ORDERS", idempotencyKey);
            if (replay != null) {
                if (replay != checkoutId) {
                    throw new IllegalStateException("IDEMPOTENCY_KEY_REUSED");
                }
                return orderCreation(checkoutId, member.getId());
            }
            CheckoutRow checkout = lockedCheckout(checkoutId);
            requireOwner(checkout.memberId(), member.getId(), "CHECKOUT_ACCESS_DENIED");
            if (!"PREPARED".equals(checkout.status())) {
                throw new IllegalStateException("CHECKOUT_NOT_PREPARED");
            }
            AddressRow address = address(checkout.addressId(), member.getId());
            List<CartSnapshot> items = checkoutItems(checkoutId);
            Map<Long, List<CartSnapshot>> byShop = items.stream()
                    .collect(Collectors.groupingBy(CartSnapshot::shopId, LinkedHashMap::new, Collectors.toList()));
            LocalDateTime now = LocalDateTime.now(clock);
            for (Map.Entry<Long, List<CartSnapshot>> shop : byShop.entrySet()) {
                BigDecimal amount = shop.getValue().stream().map(CartSnapshot::subtotal)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                String orderSn = "ENT" + ORDER_TIME.format(now) + randomToken(8);
                GeneratedKeyHolder key = new GeneratedKeyHolder();
                MapSqlParameterSource orderParameters = new MapSqlParameterSource()
                        .addValue("memberId", member.getId()).addValue("orderSn", orderSn)
                        .addValue("created", now).addValue("username", member.getUsername())
                        .addValue("amount", amount).addValue("name", address.name())
                        .addValue("phone", address.phone()).addValue("postCode", address.postCode())
                        .addValue("province", address.province()).addValue("city", address.city())
                        .addValue("region", address.region()).addValue("detail", address.detail());
                namedJdbc.update("""
                        insert into oms_order(
                            member_id,order_sn,create_time,member_username,total_amount,pay_amount,
                            freight_amount,promotion_amount,integration_amount,coupon_amount,discount_amount,
                            pay_type,source_type,status,order_type,receiver_name,receiver_phone,receiver_post_code,
                            receiver_province,receiver_city,receiver_region,receiver_detail_address,note,
                            confirm_status,delete_status,integration,growth,modify_time)
                        values(:memberId,:orderSn,:created,:username,:amount,:amount,0,0,0,0,0,0,0,0,0,
                               :name,:phone,:postCode,:province,:city,:region,:detail,'Enterprise checkout',0,0,0,0,:created)
                        """, orderParameters, key, new String[]{"id"});
                long orderId = requiredKey(key);
                for (CartSnapshot item : shop.getValue()) {
                    int changed = jdbc.update("""
                            update pms_sku_stock set lock_stock=lock_stock+?
                            where id=? and stock-lock_stock>=?
                            """, item.quantity(), item.skuId(), item.quantity());
                    if (changed != 1) {
                        throw new IllegalStateException("INSUFFICIENT_STOCK");
                    }
                    jdbc.update("""
                            insert into oms_order_item(
                                order_id,order_sn,product_id,product_pic,product_name,product_price,
                                product_quantity,product_sku_id,product_sku_code,promotion_amount,coupon_amount,
                                integration_amount,real_amount,gift_integration,gift_growth)
                            values(?,?,?,?,?,?,?,?,?,0,0,0,?,0,0)
                            """, orderId, orderSn, item.productId(), item.productPic(), item.productName(),
                            item.price(), item.quantity(), item.skuId(), item.skuCode(), item.price());
                }
                jdbc.update("""
                        insert into mms_order_shop(order_id,shop_id,parent_checkout_no,fulfillment_status)
                        values(?,?,?,'PENDING_PAYMENT')
                        """, orderId, shop.getKey(), checkout.checkoutNo());
            }
            jdbc.update("""
                    update oms_cart_item c join ec_checkout_item ci on ci.cart_item_id=c.id
                    set c.delete_status=1,c.modify_date=? where ci.checkout_id=? and c.member_id=?
                    """, now, checkoutId, member.getId());
            jdbc.update("update ec_checkout set status='ORDERED' where id=?", checkoutId);
            saveReceipt(member.getId(), "CREATE_ORDERS", idempotencyKey, "CHECKOUT", checkoutId);
            return orderCreation(checkoutId, member.getId());
        });
    }

    public PaymentView pay(long checkoutId, String idempotencyKey) {
        return payments.pay(currentMember().getId(), checkoutId, idempotencyKey);
    }

    public ShipmentView dispatch(long orderId, String idempotencyKey) {
        return logistics.dispatch(currentMember().getId(), orderId, idempotencyKey);
    }

    public OrderStatusView confirmReceipt(long orderId, String idempotencyKey) {
        requireKey(idempotencyKey);
        long memberId = currentMember().getId();
        return transactions.execute(status -> {
            Long replay = receipt(memberId, "CONFIRM_RECEIPT", idempotencyKey);
            if (replay != null) {
                return new OrderStatusView(orderId, orderStatus(orderId, memberId));
            }
            OrderRow order = lockedOrder(orderId);
            requireOwner(order.memberId(), memberId, "ORDER_ACCESS_DENIED");
            if (order.status() != 2) {
                throw new IllegalStateException("ORDER_NOT_DELIVERABLE");
            }
            LocalDateTime now = LocalDateTime.now(clock);
            jdbc.update("update oms_order set status=3,confirm_status=1,receive_time=?,modify_time=? where id=?",
                    now, now, orderId);
            jdbc.update("update mms_order_shop set fulfillment_status='COMPLETED' where order_id=?", orderId);
            jdbc.update("update ec_shipment set status='DELIVERED',delivered_at=? where order_id=?", now, orderId);
            saveReceipt(memberId, "CONFIRM_RECEIPT", idempotencyKey, "ORDER", orderId);
            return new OrderStatusView(orderId, "COMPLETED");
        });
    }

    public ReturnView requestReturn(ReturnRequest request) {
        requireKey(request.idempotencyKey());
        if (request.reason() == null || request.reason().isBlank() || request.reason().length() > 200) {
            throw new IllegalArgumentException("INVALID_RETURN_REASON");
        }
        long memberId = currentMember().getId();
        return transactions.execute(status -> {
            Long replay = receipt(memberId, "REQUEST_RETURN", request.idempotencyKey());
            if (replay != null) {
                return returnView(replay, memberId);
            }
            OrderRow order = lockedOrder(request.orderId());
            requireOwner(order.memberId(), memberId, "ORDER_ACCESS_DENIED");
            if (order.status() != 2 && order.status() != 3) {
                throw new IllegalStateException("ORDER_NOT_RETURNABLE");
            }
            Integer itemCount = jdbc.queryForObject(
                    "select count(*) from oms_order_item where id=? and order_id=?",
                    Integer.class, request.orderItemId(), request.orderId());
            if (itemCount == null || itemCount != 1) {
                throw new AccessDeniedException("ORDER_ITEM_ACCESS_DENIED");
            }
            GeneratedKeyHolder key = new GeneratedKeyHolder();
            MapSqlParameterSource parameters = new MapSqlParameterSource()
                    .addValue("orderId", request.orderId()).addValue("itemId", request.orderItemId())
                    .addValue("memberId", memberId).addValue("reason", request.reason());
            namedJdbc.update("""
                    insert into ec_return_case(order_id,order_item_id,member_id,reason,status)
                    values(:orderId,:itemId,:memberId,:reason,'REQUESTED')
                    """, parameters, key, new String[]{"id"});
            long returnId = requiredKey(key);
            jdbc.update("update mms_order_shop set fulfillment_status='AFTER_SALE' where order_id=?",
                    request.orderId());
            saveReceipt(memberId, "REQUEST_RETURN", request.idempotencyKey(), "RETURN", returnId);
            return new ReturnView(returnId, request.orderId(), request.orderItemId(), "REQUESTED");
        });
    }

    private List<CartSnapshot> selectedCartItems(long memberId, List<Long> cartIds, boolean checkoutSource) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("memberId", memberId).addValue("ids", cartIds);
        return namedJdbc.query("""
                select c.id cart_id,c.product_id,c.product_sku_id sku_id,c.quantity,c.price,
                       c.product_name,c.product_pic,c.product_sku_code,po.shop_id,sh.name shop_name,
                       s.stock,s.lock_stock
                from oms_cart_item c
                join pms_sku_stock s on s.id=c.product_sku_id and s.product_id=c.product_id
                join mms_product_ownership po on po.product_id=c.product_id
                join mms_shop sh on sh.id=po.shop_id
                where c.member_id=:memberId and c.delete_status=0 and c.id in (:ids)
                  and po.listing_status='PUBLISHED' and sh.status='ACTIVE'
                order by po.shop_id,c.id
                """, parameters, (rs, rowNum) -> cartSnapshot(rs));
    }

    private List<CartSnapshot> checkoutItems(long checkoutId) {
        return jdbc.query("""
                select ci.cart_item_id cart_id,ci.product_id,ci.sku_id,ci.quantity,ci.unit_price price,
                       ci.product_name,ci.product_pic,ci.sku_code product_sku_code,ci.shop_id,
                       sh.name shop_name,s.stock,s.lock_stock
                from ec_checkout_item ci join mms_shop sh on sh.id=ci.shop_id
                join pms_sku_stock s on s.id=ci.sku_id where ci.checkout_id=?
                order by ci.shop_id,ci.id
                """, (rs, rowNum) -> cartSnapshot(rs), checkoutId);
    }

    private CartSnapshot cartSnapshot(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new CartSnapshot(rs.getLong("cart_id"), rs.getLong("product_id"), rs.getLong("sku_id"),
                rs.getLong("shop_id"), rs.getString("shop_name"), rs.getString("product_name"),
                rs.getString("product_pic"), rs.getString("product_sku_code"), rs.getBigDecimal("price"),
                rs.getInt("quantity"), rs.getInt("stock"), rs.getInt("lock_stock"));
    }

    private CheckoutView checkout(long checkoutId, long memberId) {
        List<CheckoutRow> rows = jdbc.query("""
                select id,checkout_no,member_id,address_id,status,payable_amount from ec_checkout
                where id=? and member_id=?
                """, (rs, rowNum) -> new CheckoutRow(
                rs.getLong("id"), rs.getString("checkout_no"), rs.getLong("member_id"),
                rs.getLong("address_id"), rs.getString("status"), rs.getBigDecimal("payable_amount")),
                checkoutId, memberId);
        if (rows.isEmpty()) {
            throw new AccessDeniedException("CHECKOUT_ACCESS_DENIED");
        }
        CheckoutRow checkout = rows.get(0);
        List<CartSnapshot> items = checkoutItems(checkoutId);
        Map<Long, List<CartSnapshot>> byShop = items.stream()
                .collect(Collectors.groupingBy(CartSnapshot::shopId, LinkedHashMap::new, Collectors.toList()));
        List<ShopCheckout> shops = new ArrayList<>();
        for (Map.Entry<Long, List<CartSnapshot>> entry : byShop.entrySet()) {
            List<CheckoutItem> checkoutItems = entry.getValue().stream().map(item -> new CheckoutItem(
                    item.cartItemId(), item.productId(), item.skuId(), item.productName(), item.productPic(),
                    item.price(), item.quantity(), item.subtotal())).toList();
            BigDecimal subtotal = checkoutItems.stream().map(CheckoutItem::subtotal)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            shops.add(new ShopCheckout(entry.getKey(), entry.getValue().get(0).shopName(), checkoutItems, subtotal));
        }
        return new CheckoutView(checkout.id(), checkout.checkoutNo(), checkout.status(), checkout.payableAmount(), shops);
    }

    private OrderCreation orderCreation(long checkoutId, long memberId) {
        CheckoutView checkout = checkout(checkoutId, memberId);
        List<ChildOrder> orders = jdbc.query("""
                select o.id,o.order_sn,mos.shop_id,sh.name,o.pay_amount,mos.fulfillment_status
                from oms_order o join mms_order_shop mos on mos.order_id=o.id
                join mms_shop sh on sh.id=mos.shop_id
                where mos.parent_checkout_no=? and o.member_id=? order by o.id
                """, (rs, rowNum) -> new ChildOrder(
                rs.getLong("id"), rs.getString("order_sn"), rs.getLong("shop_id"),
                rs.getString("name"), rs.getBigDecimal("pay_amount"), rs.getString("fulfillment_status")),
                checkout.checkoutNo(), memberId);
        return new OrderCreation(checkoutId, checkout.checkoutNo(), orders);
    }

    private CheckoutRow lockedCheckout(long checkoutId) {
        List<CheckoutRow> rows = jdbc.query("""
                select id,checkout_no,member_id,address_id,status,payable_amount
                from ec_checkout where id=? for update
                """, (rs, rowNum) -> new CheckoutRow(
                rs.getLong("id"), rs.getString("checkout_no"), rs.getLong("member_id"),
                rs.getLong("address_id"), rs.getString("status"), rs.getBigDecimal("payable_amount")), checkoutId);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("CHECKOUT_NOT_FOUND");
        }
        return rows.get(0);
    }

    private AddressRow address(long addressId, long memberId) {
        List<AddressRow> rows = jdbc.query("""
                select name,phone_number,post_code,province,city,region,detail_address
                from ums_member_receive_address where id=? and member_id=?
                """, (rs, rowNum) -> new AddressRow(
                rs.getString("name"), rs.getString("phone_number"), rs.getString("post_code"),
                rs.getString("province"), rs.getString("city"), rs.getString("region"),
                rs.getString("detail_address")), addressId, memberId);
        if (rows.isEmpty()) {
            throw new AccessDeniedException("ADDRESS_ACCESS_DENIED");
        }
        return rows.get(0);
    }

    private OrderRow lockedOrder(long orderId) {
        List<OrderRow> rows = jdbc.query("select id,member_id,status from oms_order where id=? for update",
                (rs, rowNum) -> new OrderRow(rs.getLong("id"), rs.getLong("member_id"), rs.getInt("status")),
                orderId);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("ORDER_NOT_FOUND");
        }
        return rows.get(0);
    }

    private String orderStatus(long orderId, long memberId) {
        List<String> rows = jdbc.query("""
                select mos.fulfillment_status from mms_order_shop mos
                join oms_order o on o.id=mos.order_id where o.id=? and o.member_id=?
                """, (rs, rowNum) -> rs.getString(1), orderId, memberId);
        if (rows.isEmpty()) {
            throw new AccessDeniedException("ORDER_ACCESS_DENIED");
        }
        return rows.get(0);
    }

    private ReturnView returnView(long returnId, long memberId) {
        List<ReturnView> rows = jdbc.query("""
                select id,order_id,order_item_id,status from ec_return_case where id=? and member_id=?
                """, (rs, rowNum) -> new ReturnView(
                rs.getLong("id"), rs.getLong("order_id"), rs.getLong("order_item_id"), rs.getString("status")),
                returnId, memberId);
        if (rows.isEmpty()) {
            throw new AccessDeniedException("RETURN_ACCESS_DENIED");
        }
        return rows.get(0);
    }

    private CartItemView cartItem(long cartItemId, long memberId) {
        List<CartItemView> rows = jdbc.query("""
                select c.id,c.product_id,c.product_sku_id,po.shop_id,c.product_name,c.product_pic,c.price,c.quantity
                from oms_cart_item c join mms_product_ownership po on po.product_id=c.product_id
                where c.id=? and c.member_id=?
                """, (rs, rowNum) -> new CartItemView(
                rs.getLong("id"), rs.getLong("product_id"), rs.getLong("product_sku_id"),
                rs.getLong("shop_id"), rs.getString("product_name"), rs.getString("product_pic"),
                rs.getBigDecimal("price"), rs.getInt("quantity")), cartItemId, memberId);
        if (rows.isEmpty()) {
            throw new IllegalStateException("CART_RECEIPT_MISSING");
        }
        return rows.get(0);
    }

    private Long receipt(long memberId, String actionType, String key) {
        List<Long> ids = jdbc.query("""
                select resource_id from ec_action_receipt
                where member_id=? and action_type=? and idempotency_key=?
                """, (rs, rowNum) -> rs.getLong(1), memberId, actionType, key);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private void saveReceipt(long memberId, String actionType, String key, String resourceType, long resourceId) {
        jdbc.update("""
                insert into ec_action_receipt(member_id,action_type,idempotency_key,resource_type,resource_id)
                values(?,?,?,?,?)
                """, memberId, actionType, key, resourceType, resourceId);
    }

    private UmsMember currentMember() {
        UmsMember member = members.getCurrentMember();
        if (member == null || member.getId() == null || !Integer.valueOf(1).equals(member.getStatus())) {
            throw new AccessDeniedException("MEMBER_REQUIRED");
        }
        return member;
    }

    private static void validateCheckoutRequest(CheckoutRequest request) {
        if (request == null || request.cartItemIds() == null || request.cartItemIds().isEmpty()
                || request.cartItemIds().size() > 100) {
            throw new IllegalArgumentException("INVALID_CART_SELECTION");
        }
        if (request.paymentMethod() == null
                || !List.of("SANDBOX", "ALIPAY", "WECHAT").contains(request.paymentMethod().toUpperCase())) {
            throw new IllegalArgumentException("INVALID_PAYMENT_METHOD");
        }
    }

    private static void requireKey(String value) {
        if (value == null || value.isBlank() || value.length() > 100) {
            throw new IllegalArgumentException("INVALID_IDEMPOTENCY_KEY");
        }
    }

    private static void requireOwner(long actualMemberId, long expectedMemberId, String message) {
        if (actualMemberId != expectedMemberId) {
            throw new AccessDeniedException(message);
        }
    }

    private static long requiredKey(GeneratedKeyHolder keyHolder) {
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("GENERATED_KEY_MISSING");
        }
        return key.longValue();
    }

    private static String randomToken(int length) {
        return UUID.randomUUID().toString().replace("-", "").substring(0, length).toUpperCase();
    }

    private record ProductRow(long productId, long skuId, long shopId, String name, String pic,
                              String skuCode, BigDecimal price, int stock, int lockStock,
                              long categoryId, String brand, String productSn) {
    }

    private record CartSnapshot(long cartItemId, long productId, long skuId, long shopId, String shopName,
                                String productName, String productPic, String skuCode, BigDecimal price,
                                int quantity, int stock, int lockStock) {
        BigDecimal subtotal() {
            return price.multiply(BigDecimal.valueOf(quantity));
        }
    }

    private record CheckoutRow(long id, String checkoutNo, long memberId, long addressId,
                               String status, BigDecimal payableAmount) {
    }

    private record AddressRow(String name, String phone, String postCode, String province,
                              String city, String region, String detail) {
    }

    private record OrderRow(long id, long memberId, int status) {
    }
}
