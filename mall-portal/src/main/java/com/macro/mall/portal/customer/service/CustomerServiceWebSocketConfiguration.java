package com.macro.mall.portal.customer.service;

import com.macro.mall.portal.service.UmsMemberService;
import com.macro.mall.security.util.JwtTokenUtil;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@Configuration
@EnableWebSocketMessageBroker
public class CustomerServiceWebSocketConfiguration implements WebSocketMessageBrokerConfigurer {

    private static final Pattern CONVERSATION_TOPIC =
            Pattern.compile("^/topic/customer-service/conversations/([0-9]+)$");
    private static final Pattern SHOP_TOPIC =
            Pattern.compile("^/topic/customer-service/shops/([0-9]+)$");

    private final JwtTokenUtil tokens;
    private final UmsMemberService members;
    private final NamedParameterJdbcTemplate jdbc;

    @Value("${jwt.tokenHead:Bearer }")
    private String tokenHead;

    public CustomerServiceWebSocketConfiguration(
            JwtTokenUtil tokens,
            UmsMemberService members,
            DataSource dataSource) {
        this.tokens = tokens;
        this.members = members;
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws/customer-service")
                .setAllowedOriginPatterns("http://127.0.0.1:*", "http://localhost:*");
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
                if (StompCommand.CONNECT.equals(accessor.getCommand())) {
                    authenticate(accessor);
                } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
                    authorizeSubscription(accessor.getUser(), accessor.getDestination());
                } else if (StompCommand.SEND.equals(accessor.getCommand())) {
                    throw new AccessDeniedException("CUSTOMER_SERVICE_WEBSOCKET_READ_ONLY");
                }
                return message;
            }
        });
    }

    void authorizeSubscription(Principal principal, String destination) {
        if (principal == null || destination == null) {
            throw new AccessDeniedException("CUSTOMER_SERVICE_WEBSOCKET_AUTH_REQUIRED");
        }
        long memberId = memberId(principal.getName());
        Matcher conversation = CONVERSATION_TOPIC.matcher(destination);
        if (conversation.matches()) {
            long conversationId = Long.parseLong(conversation.group(1));
            Long allowed = jdbc.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM cs_conversation conversation
                    WHERE conversation.id=:conversationId
                      AND (conversation.member_id=:memberId OR EXISTS (
                          SELECT 1 FROM mms_shop_staff staff
                          WHERE staff.shop_id=conversation.shop_id AND staff.member_id=:memberId
                            AND staff.status='ENABLED'
                      ))
                    """,
                    Map.of("conversationId", conversationId, "memberId", memberId),
                    Long.class);
            requireAllowed(allowed);
            return;
        }
        Matcher shop = SHOP_TOPIC.matcher(destination);
        if (shop.matches()) {
            long shopId = Long.parseLong(shop.group(1));
            Long allowed = jdbc.queryForObject(
                    """
                    SELECT COUNT(*) FROM mms_shop_staff
                    WHERE shop_id=:shopId AND member_id=:memberId AND status='ENABLED'
                    """,
                    Map.of("shopId", shopId, "memberId", memberId),
                    Long.class);
            requireAllowed(allowed);
            return;
        }
        throw new AccessDeniedException("CUSTOMER_SERVICE_WEBSOCKET_DESTINATION_DENIED");
    }

    private void authenticate(StompHeaderAccessor accessor) {
        List<String> headers = accessor.getNativeHeader(HttpHeaders.AUTHORIZATION);
        if (headers == null || headers.size() != 1) {
            throw new AccessDeniedException("CUSTOMER_SERVICE_WEBSOCKET_AUTH_REQUIRED");
        }
        String supplied = headers.get(0);
        if (!supplied.startsWith(tokenHead)) {
            throw new AccessDeniedException("CUSTOMER_SERVICE_WEBSOCKET_AUTH_REQUIRED");
        }
        String token = supplied.substring(tokenHead.length());
        String username = tokens.getUserNameFromToken(token);
        if (username == null) {
            throw new AccessDeniedException("CUSTOMER_SERVICE_WEBSOCKET_TOKEN_INVALID");
        }
        UserDetails details = members.loadUserByUsername(username);
        if (!tokens.validateToken(token, details) || !details.isEnabled()) {
            throw new AccessDeniedException("CUSTOMER_SERVICE_WEBSOCKET_TOKEN_INVALID");
        }
        accessor.setUser(new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities()));
    }

    private long memberId(String username) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM ums_member WHERE username=:username AND status=1",
                Map.of("username", username),
                Long.class);
        if (ids.size() != 1) {
            throw new AccessDeniedException("CUSTOMER_SERVICE_WEBSOCKET_AUTH_REQUIRED");
        }
        return ids.get(0);
    }

    private static void requireAllowed(Long allowed) {
        if (allowed == null || allowed != 1L) {
            throw new AccessDeniedException("CUSTOMER_SERVICE_WEBSOCKET_SUBSCRIPTION_DENIED");
        }
    }
}
