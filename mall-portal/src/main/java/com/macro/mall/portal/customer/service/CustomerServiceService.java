package com.macro.mall.portal.customer.service;

import static com.macro.mall.portal.customer.service.CustomerServiceModels.*;
import static com.macro.mall.portal.merchant.MerchantAuthorization.ShopRole.CUSTOMER_SERVICE;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.merchant.MerchantAuthorization;
import com.macro.mall.portal.service.UmsMemberService;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CustomerServiceService {

    private final NamedParameterJdbcTemplate jdbc;
    private final UmsMemberService members;
    private final MerchantAuthorization authorization;
    private final CustomerServiceRouter router;
    private final TransactionTemplate transactions;
    private final SimpMessagingTemplate socket;

    public CustomerServiceService(
            DataSource dataSource,
            UmsMemberService members,
            MerchantAuthorization authorization,
            CustomerServiceRouter router) {
        this(dataSource, members, authorization, router, (SimpMessagingTemplate) null);
    }

    @Autowired
    public CustomerServiceService(
            DataSource dataSource,
            UmsMemberService members,
            MerchantAuthorization authorization,
            CustomerServiceRouter router,
            ObjectProvider<SimpMessagingTemplate> socketProvider) {
        this(dataSource, members, authorization, router, socketProvider.getIfAvailable());
    }

    private CustomerServiceService(
            DataSource dataSource,
            UmsMemberService members,
            MerchantAuthorization authorization,
            CustomerServiceRouter router,
            SimpMessagingTemplate socket) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
        this.members = members;
        this.authorization = authorization;
        this.router = router;
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.socket = socket;
    }

    public ConversationView createConversation(ConversationRequest request) {
        long memberId = currentMemberId();
        long shopId = route(request.sourceType(), request.sourceId());
        ConversationView created = transactions.execute(status -> {
            KeyHolder keys = new GeneratedKeyHolder();
            jdbc.getJdbcOperations().update(conversationInsert(memberId, shopId, request), keys);
            long conversationId = keys.getKey().longValue();
            insertMessage(
                    conversationId,
                    "CUSTOMER",
                    memberId,
                    "TEXT",
                    request.initialMessage(),
                    null,
                    "initial-" + conversationId);
            audit(conversationId, shopId, "ENQUEUED", memberId, "{\"channel\":\"" + request.channel() + "\"}");
            if (isOffline(shopId)) {
                createOfflineTicket(conversationId, shopId, memberId);
                jdbc.update(
                        "UPDATE cs_conversation SET status='ESCALATED',priority=90 WHERE id=:conversationId",
                        Map.of("conversationId", conversationId));
                audit(conversationId, shopId, "OFFLINE_ESCALATION", memberId, "{\"reason\":\"no_online_staff\"}");
            }
            return conversation(conversationId);
        });
        publishConversation(created);
        return created;
    }

    public List<ConversationView> queue(long shopId) {
        authorization.requireShopRole(shopId, CUSTOMER_SERVICE);
        return jdbc.query(
                conversationSelect() + " WHERE conversation.shop_id=:shopId AND conversation.status IN ('QUEUED','ASSIGNED','ESCALATED') ORDER BY conversation.priority DESC,conversation.queued_at",
                Map.of("shopId", shopId),
                this::mapConversation);
    }

    public ConversationView conversation(long conversationId) {
        ConversationView conversation = rawConversation(conversationId);
        requireParticipant(conversation);
        return conversation;
    }

    public ConversationView accept(long conversationId) {
        ConversationView existing = rawConversation(conversationId);
        long memberId = authorization.currentMemberId();
        authorization.requireShopRole(memberId, existing.shopId(), CUSTOMER_SERVICE);
        long staffId = staffId(existing.shopId(), memberId);
        ConversationView accepted = transactions.execute(status -> {
            Map<String, Object> locked = lockedConversation(conversationId);
            String currentStatus = (String) locked.get("status");
            if ("ACTIVE".equals(currentStatus) && acceptedBy(conversationId, staffId)) {
                return rawConversation(conversationId);
            }
            if (!("QUEUED".equals(currentStatus) || "ASSIGNED".equals(currentStatus) || "ESCALATED".equals(currentStatus))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "CONVERSATION_NOT_ACCEPTABLE");
            }
            if ("ASSIGNED".equals(currentStatus) && !offeredTo(conversationId, staffId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "CONVERSATION_ASSIGNED_TO_ANOTHER_STAFF");
            }
            int updated = jdbc.update(
                    "UPDATE cs_assignment SET status='ACCEPTED',accepted_at=NOW(6) WHERE conversation_id=:conversationId AND staff_id=:staffId AND status='OFFERED'",
                    Map.of("conversationId", conversationId, "staffId", staffId));
            if (updated == 0) {
                jdbc.update(
                        "INSERT INTO cs_assignment (conversation_id,shop_id,staff_id,status,accepted_at) VALUES (:conversationId,:shopId,:staffId,'ACCEPTED',NOW(6))",
                        Map.of("conversationId", conversationId, "shopId", existing.shopId(), "staffId", staffId));
            }
            jdbc.update(
                    "UPDATE cs_conversation SET status='ACTIVE',accepted_at=COALESCE(accepted_at,NOW(6)),version=version+1 WHERE id=:conversationId",
                    Map.of("conversationId", conversationId));
            audit(conversationId, existing.shopId(), "STAFF_ACCEPTED", memberId, "{\"staffId\":" + staffId + "}");
            return rawConversation(conversationId);
        });
        publishConversation(accepted);
        return accepted;
    }

    public MessageView sendMessage(long conversationId, MessageRequest request) {
        ConversationView conversation = rawConversation(conversationId);
        if ("CLOSED".equals(conversation.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "CONVERSATION_CLOSED");
        }
        long memberId = currentMemberId();
        String senderType;
        if (conversation.memberId() == memberId) {
            senderType = "CUSTOMER";
        } else {
            authorization.requireShopRole(memberId, conversation.shopId(), CUSTOMER_SERVICE);
            long staffId = staffId(conversation.shopId(), memberId);
            if (!acceptedBy(conversationId, staffId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "CONVERSATION_NOT_ASSIGNED_TO_STAFF");
            }
            senderType = "STAFF";
        }
        MessageView sent;
        try {
            sent = transactions.execute(status -> {
                long messageId = insertMessage(
                        conversationId,
                        senderType,
                        memberId,
                        request.contentType(),
                        request.content(),
                        request.attachmentUrl(),
                        request.clientMessageId());
                jdbc.update(
                        "UPDATE cs_conversation SET updated_at=NOW(6),version=version+1 WHERE id=:conversationId",
                        Map.of("conversationId", conversationId));
                return message(messageId);
            });
        } catch (DuplicateKeyException exception) {
            sent = messageByClientId(conversationId, request.clientMessageId());
        }
        publishMessage(conversation, sent);
        return sent;
    }

    public List<MessageView> messages(long conversationId) {
        ConversationView conversation = rawConversation(conversationId);
        requireParticipant(conversation);
        return jdbc.query(
                """
                SELECT id,conversation_id,sender_type,sender_member_id,content_type,content,
                       attachment_url,client_message_id,created_at
                FROM cs_message WHERE conversation_id=:conversationId ORDER BY created_at,id
                """,
                Map.of("conversationId", conversationId),
                this::mapMessage);
    }

    public ConversationView transfer(long conversationId, TransferRequest request) {
        ConversationView conversation = rawConversation(conversationId);
        long memberId = authorization.currentMemberId();
        authorization.requireShopRole(memberId, conversation.shopId(), CUSTOMER_SERVICE);
        long currentStaffId = staffId(conversation.shopId(), memberId);
        requireTargetStaff(conversation.shopId(), request.targetStaffId());
        if (currentStaffId == request.targetStaffId()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "TRANSFER_TARGET_MUST_DIFFER");
        }
        ConversationView transferred = transactions.execute(status -> {
            lockedConversation(conversationId);
            Long assignmentId = acceptedAssignment(conversationId, currentStaffId);
            if (assignmentId == null) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "CONVERSATION_NOT_ASSIGNED_TO_STAFF");
            }
            jdbc.update(
                    "UPDATE cs_assignment SET status='TRANSFERRED',ended_at=NOW(6) WHERE id=:assignmentId",
                    Map.of("assignmentId", assignmentId));
            jdbc.update(
                    """
                    INSERT INTO cs_assignment
                        (conversation_id,shop_id,staff_id,status,transfer_from_assignment_id)
                    VALUES (:conversationId,:shopId,:staffId,'OFFERED',:assignmentId)
                    """,
                    Map.of(
                            "conversationId", conversationId,
                            "shopId", conversation.shopId(),
                            "staffId", request.targetStaffId(),
                            "assignmentId", assignmentId));
            jdbc.update(
                    "UPDATE cs_conversation SET status='ASSIGNED',version=version+1,updated_at=NOW(6) WHERE id=:conversationId",
                    Map.of("conversationId", conversationId));
            audit(conversationId, conversation.shopId(), "TRANSFERRED", memberId,
                    "{\"targetStaffId\":" + request.targetStaffId() + ",\"reason\":\"" + jsonText(request.reason()) + "\"}");
            return rawConversation(conversationId);
        });
        publishConversation(transferred);
        return transferred;
    }

    public ConversationView close(long conversationId, String reason) {
        ConversationView conversation = rawConversation(conversationId);
        long memberId = authorization.currentMemberId();
        authorization.requireShopRole(memberId, conversation.shopId(), CUSTOMER_SERVICE);
        long staffId = staffId(conversation.shopId(), memberId);
        if (!acceptedBy(conversationId, staffId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "CONVERSATION_NOT_ASSIGNED_TO_STAFF");
        }
        ConversationView closed = transactions.execute(status -> {
            lockedConversation(conversationId);
            jdbc.update(
                    "UPDATE cs_assignment SET status='ENDED',ended_at=NOW(6) WHERE conversation_id=:conversationId AND status='ACCEPTED'",
                    Map.of("conversationId", conversationId));
            jdbc.update(
                    "UPDATE cs_conversation SET status='CLOSED',closed_at=NOW(6),updated_at=NOW(6),version=version+1 WHERE id=:conversationId",
                    Map.of("conversationId", conversationId));
            audit(conversationId, conversation.shopId(), "CLOSED", memberId,
                    "{\"reason\":\"" + jsonText(reason) + "\"}");
            return rawConversation(conversationId);
        });
        publishConversation(closed);
        return closed;
    }

    public OfflineTicketView escalateOffline(long conversationId) {
        ConversationView conversation = rawConversation(conversationId);
        if (conversation.memberId() != currentMemberId()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "CONVERSATION_ACCESS_DENIED");
        }
        OfflineTicketView ticket = transactions.execute(status -> {
            jdbc.update(
                    "UPDATE cs_conversation SET status='ESCALATED',priority=90,updated_at=NOW(6),version=version+1 WHERE id=:conversationId AND status<>'CLOSED'",
                    Map.of("conversationId", conversationId));
            createOfflineTicket(conversationId, conversation.shopId(), conversation.memberId());
            audit(conversationId, conversation.shopId(), "OFFLINE_ESCALATION", conversation.memberId(), "{\"requestedBy\":\"customer\"}");
            return offlineTicket(conversationId);
        });
        publishConversation(rawConversation(conversationId));
        return ticket;
    }

    private long route(String sourceType, long sourceId) {
        return switch (sourceType) {
            case "PRODUCT" -> router.route(new CustomerServiceRouter.ProductQuestion(sourceId));
            case "ORDER", "AFTER_SALE" -> router.route(new CustomerServiceRouter.OrderQuestion(sourceId));
            case "SHOP", "AGENT" -> router.route(new CustomerServiceRouter.ShopQuestion(sourceId));
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CUSTOMER_SERVICE_SOURCE_INVALID");
        };
    }

    private void requireParticipant(ConversationView conversation) {
        long memberId = currentMemberId();
        if (conversation.memberId() != memberId) {
            authorization.requireShopRole(memberId, conversation.shopId(), CUSTOMER_SERVICE);
        }
    }

    private long currentMemberId() {
        UmsMember member;
        try {
            member = members.getCurrentMember();
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "MEMBER_AUTHENTICATION_REQUIRED", exception);
        }
        if (member == null || member.getId() == null || !Integer.valueOf(1).equals(member.getStatus())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "MEMBER_AUTHENTICATION_REQUIRED");
        }
        return member.getId();
    }

    private long staffId(long shopId, long memberId) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM mms_shop_staff WHERE shop_id=:shopId AND member_id=:memberId AND status='ENABLED'",
                Map.of("shopId", shopId, "memberId", memberId),
                Long.class);
        if (ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SHOP_ACCESS_DENIED");
        }
        return ids.get(0);
    }

    private void requireTargetStaff(long shopId, long staffId) {
        Long count = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM mms_shop_staff
                WHERE id=:staffId AND shop_id=:shopId AND status='ENABLED'
                  AND role IN ('OWNER','ADMIN','CUSTOMER_SERVICE')
                """,
                Map.of("staffId", staffId, "shopId", shopId),
                Long.class);
        if (count == null || count != 1L) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "TRANSFER_TARGET_NOT_IN_SHOP");
        }
    }

    private boolean acceptedBy(long conversationId, long staffId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM cs_assignment WHERE conversation_id=:conversationId AND staff_id=:staffId AND status='ACCEPTED'",
                Map.of("conversationId", conversationId, "staffId", staffId),
                Long.class);
        return count != null && count == 1L;
    }

    private boolean offeredTo(long conversationId, long staffId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM cs_assignment WHERE conversation_id=:conversationId AND staff_id=:staffId AND status='OFFERED'",
                Map.of("conversationId", conversationId, "staffId", staffId),
                Long.class);
        return count != null && count == 1L;
    }

    private Long acceptedAssignment(long conversationId, long staffId) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM cs_assignment WHERE conversation_id=:conversationId AND staff_id=:staffId AND status='ACCEPTED' ORDER BY id DESC LIMIT 1",
                Map.of("conversationId", conversationId, "staffId", staffId),
                Long.class);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private Map<String, Object> lockedConversation(long conversationId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id,shop_id,status FROM cs_conversation WHERE id=:conversationId FOR UPDATE",
                Map.of("conversationId", conversationId));
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND");
        }
        return rows.get(0);
    }

    private ConversationView rawConversation(long conversationId) {
        List<ConversationView> rows = jdbc.query(
                conversationSelect() + " WHERE conversation.id=:conversationId",
                Map.of("conversationId", conversationId),
                this::mapConversation);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND");
        }
        return rows.get(0);
    }

    private String conversationSelect() {
        return """
                SELECT conversation.id,conversation.shop_id,conversation.member_id,shop.name AS shop_name,
                       conversation.source_type,conversation.source_id,conversation.channel,conversation.status,
                       conversation.priority,conversation.subject,conversation.agent_summary,conversation.queued_at,
                       conversation.accepted_at,conversation.closed_at,conversation.updated_at
                FROM cs_conversation conversation JOIN mms_shop shop ON shop.id=conversation.shop_id
                """;
    }

    private ConversationView mapConversation(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new ConversationView(
                row.getLong("id"), row.getLong("shop_id"), row.getLong("member_id"), row.getString("shop_name"),
                row.getString("source_type"), (Long) row.getObject("source_id"), row.getString("channel"),
                row.getString("status"), row.getInt("priority"), row.getString("subject"),
                row.getString("agent_summary"), row.getObject("queued_at", LocalDateTime.class),
                row.getObject("accepted_at", LocalDateTime.class), row.getObject("closed_at", LocalDateTime.class),
                row.getObject("updated_at", LocalDateTime.class));
    }

    private long insertMessage(
            long conversationId,
            String senderType,
            Long senderMemberId,
            String contentType,
            String content,
            String attachmentUrl,
            String clientMessageId) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.getJdbcOperations().update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                    INSERT INTO cs_message
                        (conversation_id,sender_type,sender_member_id,content_type,content,attachment_url,client_message_id)
                    VALUES (?,?,?,?,?,?,?)
                    """,
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, conversationId);
            statement.setString(2, senderType);
            if (senderMemberId == null) {
                statement.setNull(3, java.sql.Types.BIGINT);
            } else {
                statement.setLong(3, senderMemberId);
            }
            statement.setString(4, contentType);
            statement.setString(5, content);
            statement.setString(6, attachmentUrl);
            statement.setString(7, clientMessageId);
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    private MessageView message(long messageId) {
        return jdbc.queryForObject(
                """
                SELECT id,conversation_id,sender_type,sender_member_id,content_type,content,
                       attachment_url,client_message_id,created_at
                FROM cs_message WHERE id=:messageId
                """,
                Map.of("messageId", messageId),
                this::mapMessage);
    }

    private MessageView messageByClientId(long conversationId, String clientMessageId) {
        return jdbc.queryForObject(
                """
                SELECT id,conversation_id,sender_type,sender_member_id,content_type,content,
                       attachment_url,client_message_id,created_at
                FROM cs_message WHERE conversation_id=:conversationId AND client_message_id=:clientMessageId
                """,
                Map.of("conversationId", conversationId, "clientMessageId", clientMessageId),
                this::mapMessage);
    }

    private MessageView mapMessage(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new MessageView(
                row.getLong("id"), row.getLong("conversation_id"), row.getString("sender_type"),
                (Long) row.getObject("sender_member_id"), row.getString("content_type"), row.getString("content"),
                row.getString("attachment_url"), row.getString("client_message_id"),
                row.getObject("created_at", LocalDateTime.class));
    }

    private PreparedStatementCreator conversationInsert(
            long memberId,
            long shopId,
            ConversationRequest request) {
        return connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                    INSERT INTO cs_conversation
                        (shop_id,member_id,source_type,source_id,channel,status,priority,subject,agent_summary)
                    VALUES (?,?,?,?,?,'QUEUED',50,?,?)
                    """,
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, shopId);
            statement.setLong(2, memberId);
            statement.setString(3, request.sourceType());
            statement.setLong(4, request.sourceId());
            statement.setString(5, request.channel());
            statement.setString(6, request.subject());
            statement.setString(7, request.agentSummary());
            return statement;
        };
    }

    private boolean isOffline(long shopId) {
        Long online = jdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM mms_shop shop
                JOIN mms_shop_staff staff ON staff.shop_id=shop.id
                WHERE shop.id=:shopId AND shop.customer_service_status<>'OFFLINE'
                  AND staff.status='ENABLED' AND staff.role IN ('OWNER','ADMIN','CUSTOMER_SERVICE')
                """,
                Map.of("shopId", shopId),
                Long.class);
        return online == null || online == 0L;
    }

    private void createOfflineTicket(long conversationId, long shopId, long memberId) {
        jdbc.update(
                """
                INSERT INTO cs_offline_ticket
                    (conversation_id,shop_id,member_id,status,promised_reply_at)
                VALUES (:conversationId,:shopId,:memberId,'OPEN',DATE_ADD(NOW(6),INTERVAL 1 DAY))
                ON DUPLICATE KEY UPDATE status=IF(status='RESOLVED',status,'OPEN')
                """,
                Map.of("conversationId", conversationId, "shopId", shopId, "memberId", memberId));
    }

    private OfflineTicketView offlineTicket(long conversationId) {
        return jdbc.queryForObject(
                """
                SELECT id,conversation_id,shop_id,status,promised_reply_at,created_at
                FROM cs_offline_ticket WHERE conversation_id=:conversationId
                """,
                Map.of("conversationId", conversationId),
                (row, index) -> new OfflineTicketView(
                        row.getLong("id"), row.getLong("conversation_id"), row.getLong("shop_id"),
                        row.getString("status"), row.getObject("promised_reply_at", LocalDateTime.class),
                        row.getObject("created_at", LocalDateTime.class)));
    }

    private void audit(long conversationId, long shopId, String eventType, Long actorMemberId, String detailJson) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("conversationId", conversationId)
                .addValue("shopId", shopId)
                .addValue("eventType", eventType)
                .addValue("actorMemberId", actorMemberId)
                .addValue("detailJson", detailJson);
        jdbc.update(
                """
                INSERT INTO cs_queue_event (conversation_id,shop_id,event_type,actor_member_id,detail_json)
                VALUES (:conversationId,:shopId,:eventType,:actorMemberId,CAST(:detailJson AS JSON))
                """,
                parameters);
    }

    private static String jsonText(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "\\r").replace("\n", "\\n");
    }

    private void publishConversation(ConversationView conversation) {
        if (socket == null || conversation == null) {
            return;
        }
        socket.convertAndSend(
                "/topic/customer-service/conversations/" + conversation.id(),
                conversation);
        socket.convertAndSend(
                "/topic/customer-service/shops/" + conversation.shopId(),
                conversation);
    }

    private void publishMessage(ConversationView conversation, MessageView message) {
        if (socket == null || conversation == null || message == null) {
            return;
        }
        socket.convertAndSend(
                "/topic/customer-service/conversations/" + conversation.id(),
                message);
        socket.convertAndSend(
                "/topic/customer-service/shops/" + conversation.shopId(),
                message);
    }
}
