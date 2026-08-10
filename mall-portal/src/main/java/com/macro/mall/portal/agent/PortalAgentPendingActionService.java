package com.macro.mall.portal.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.agent.domain.port.CheckoutPort.PendingWrite;
import com.macro.mall.portal.customer.service.CustomerServiceModels.ConversationRequest;
import com.macro.mall.portal.customer.service.CustomerServiceService;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceService;
import com.macro.mall.portal.service.UmsMemberService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PortalAgentPendingActionService {
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:-]{8,100}");

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final UmsMemberService members;
    private final ConsumerCommerceService commerce;
    private final CustomerServiceService customerService;
    private final ObjectMapper json;
    private final Clock clock;

    public PortalAgentPendingActionService(DataSource dataSource, UmsMemberService members,
                                           ConsumerCommerceService commerce,
                                           CustomerServiceService customerService,
                                           ObjectMapper json, Clock clock) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.members = members;
        this.commerce = commerce;
        this.customerService = customerService;
        this.json = json;
        this.clock = clock;
    }

    public PendingWrite prepare(long conversationId, long memberId, String actionType,
                                Map<String, ?> payload, String idempotencyKey) {
        requireOwner(memberId);
        if (conversationId < 1 || !List.of("CREATE_ORDER", "HUMAN_HANDOFF").contains(actionType)
                || payload == null || !KEY.matcher(idempotencyKey == null ? "" : idempotencyKey).matches()) {
            throw new IllegalArgumentException("INVALID_AGENT_ACTION");
        }
        return transactions.execute(status -> {
            List<ActionRow> replay = findByKey(memberId, actionType, idempotencyKey);
            if (!replay.isEmpty()) {
                return pendingView(replay.get(0));
            }
            LocalDateTime expires = LocalDateTime.now(clock).plusMinutes(10);
            jdbc.update("""
                    insert into ec_agent_pending_action(
                        conversation_id,member_id,action_type,payload_json,idempotency_key,status,expires_at)
                    values(?,?,?,?,?,'PENDING',?)
                    """, conversationId, memberId, actionType, write(payload), idempotencyKey, expires);
            ActionRow row = findByKey(memberId, actionType, idempotencyKey).get(0);
            return pendingView(row);
        });
    }

    public ActionResult confirm(long actionId) {
        long memberId = currentMemberId();
        return transactions.execute(status -> {
            ActionRow action = locked(actionId);
            requireOwner(action.memberId());
            if ("EXECUTED".equals(action.status())) {
                return new ActionResult(action.id(), action.actionType(), action.status(),
                        action.resultType(), action.resultId(), true);
            }
            if (!"PENDING".equals(action.status())
                    || !LocalDateTime.now(clock).isBefore(action.expiresAt())) {
                throw new IllegalStateException("AGENT_ACTION_NOT_CONFIRMABLE");
            }
            Map<String, Object> payload = read(action.payloadJson());
            ActionExecution execution = switch (action.actionType()) {
                case "CREATE_ORDER" -> executeOrder(payload, action.idempotencyKey());
                case "HUMAN_HANDOFF" -> executeHandoff(payload);
                default -> throw new IllegalStateException("UNSUPPORTED_AGENT_ACTION");
            };
            LocalDateTime now = LocalDateTime.now(clock);
            int changed = jdbc.update("""
                    update ec_agent_pending_action
                    set status='EXECUTED',result_type=?,result_id=?,executed_at=?
                    where id=? and member_id=? and status='PENDING'
                    """, execution.type(), execution.id(), now, action.id(), memberId);
            if (changed != 1) {
                throw new IllegalStateException("AGENT_ACTION_CONFIRMATION_CONFLICT");
            }
            return new ActionResult(action.id(), action.actionType(), "EXECUTED",
                    execution.type(), execution.id(), false);
        });
    }

    public void cancel(long actionId) {
        long memberId = currentMemberId();
        int changed = jdbc.update("""
                update ec_agent_pending_action set status='CANCELLED'
                where id=? and member_id=? and status='PENDING' and expires_at>?
                """, actionId, memberId, LocalDateTime.now(clock));
        if (changed != 1) {
            throw new IllegalStateException("AGENT_ACTION_NOT_CANCELLABLE");
        }
    }

    public PendingWrite pending(long conversationId) {
        long memberId = currentMemberId();
        List<ActionRow> rows = jdbc.query("""
                select id,conversation_id,member_id,action_type,payload_json,idempotency_key,status,
                       expires_at,result_type,result_id
                from ec_agent_pending_action
                where conversation_id=? and member_id=? and status='PENDING' and expires_at>?
                order by id desc limit 1
                """, (rs, rowNum) -> map(rs), conversationId, memberId, LocalDateTime.now(clock));
        return rows.isEmpty() ? null : pendingView(rows.get(0));
    }

    private ActionExecution executeOrder(Map<String, Object> payload, String idempotencyKey) {
        long checkoutId = number(payload, "checkoutId");
        var result = commerce.createOrders(checkoutId, idempotencyKey);
        return new ActionExecution("CHECKOUT", result.checkoutId());
    }

    private ActionExecution executeHandoff(Map<String, Object> payload) {
        String sourceType = text(payload, "sourceType");
        long sourceId = number(payload, "sourceId");
        String reason = text(payload, "reason");
        var conversation = customerService.createConversation(new ConversationRequest(
                sourceType, sourceId, "AGENT", "AI shopping assistant handoff",
                reason, "Please continue with a human service specialist."));
        return new ActionExecution("CUSTOMER_SERVICE_CONVERSATION", conversation.id());
    }

    private List<ActionRow> findByKey(long memberId, String type, String key) {
        return jdbc.query("""
                select id,conversation_id,member_id,action_type,payload_json,idempotency_key,status,
                       expires_at,result_type,result_id
                from ec_agent_pending_action
                where member_id=? and action_type=? and idempotency_key=?
                """, (rs, rowNum) -> map(rs), memberId, type, key);
    }

    private ActionRow locked(long id) {
        List<ActionRow> rows = jdbc.query("""
                select id,conversation_id,member_id,action_type,payload_json,idempotency_key,status,
                       expires_at,result_type,result_id
                from ec_agent_pending_action where id=? for update
                """, (rs, rowNum) -> map(rs), id);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("AGENT_ACTION_NOT_FOUND");
        }
        return rows.get(0);
    }

    private static ActionRow map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ActionRow(rs.getLong("id"), rs.getLong("conversation_id"),
                rs.getLong("member_id"), rs.getString("action_type"), rs.getString("payload_json"),
                rs.getString("idempotency_key"), rs.getString("status"),
                rs.getTimestamp("expires_at").toLocalDateTime(), rs.getString("result_type"),
                rs.getObject("result_id", Long.class));
    }

    private PendingWrite pendingView(ActionRow row) {
        return new PendingWrite(row.id(), row.actionType(), row.status(),
                row.expiresAt().atZone(clock.getZone()).toInstant());
    }

    private long currentMemberId() {
        var member = members.getCurrentMember();
        if (member == null || member.getId() == null) {
            throw new AccessDeniedException("MEMBER_REQUIRED");
        }
        return member.getId();
    }

    private void requireOwner(long memberId) {
        if (currentMemberId() != memberId) {
            throw new AccessDeniedException("AGENT_ACTION_OWNER_MISMATCH");
        }
    }

    private String write(Map<String, ?> payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("INVALID_AGENT_ACTION_PAYLOAD", e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> read(String payload) {
        try {
            return json.readValue(payload, Map.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("INVALID_PERSISTED_AGENT_ACTION", e);
        }
    }

    private static long number(Map<String, Object> payload, String field) {
        Object value = payload.get(field);
        if (!(value instanceof Number number) || number.longValue() < 1) {
            throw new IllegalStateException("INVALID_PERSISTED_AGENT_ACTION");
        }
        return number.longValue();
    }

    private static String text(Map<String, Object> payload, String field) {
        Object value = payload.get(field);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalStateException("INVALID_PERSISTED_AGENT_ACTION");
        }
        return text;
    }

    private record ActionRow(long id, long conversationId, long memberId, String actionType,
                             String payloadJson, String idempotencyKey, String status,
                             LocalDateTime expiresAt, String resultType, Long resultId) {
    }

    private record ActionExecution(String type, long id) {
    }

    public record ActionResult(long actionId, String actionType, String status,
                               String resultType, Long resultId, boolean replayed) {
    }
}
