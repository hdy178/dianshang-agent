package com.macro.mall.portal.provider;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class SmsDeliveryAuditRepository {
    private final NamedParameterJdbcTemplate jdbc;
    private final long cooldownSeconds;

    public SmsDeliveryAuditRepository(DataSource dataSource,
                                      @Value("${mall.sms.cooldown-seconds:60}") long cooldownSeconds) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
        this.cooldownSeconds = cooldownSeconds;
    }

    public void assertSendAllowed(String telephone, Clock clock) {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusSeconds(cooldownSeconds);
        Integer count = jdbc.queryForObject("""
                select count(*) from ec_sms_delivery
                where telephone=:telephone
                  and status in ('SANDBOX_DELIVERED','DELIVERED')
                  and created_at>=:cutoff
                """, new MapSqlParameterSource()
                .addValue("telephone", telephone)
                .addValue("cutoff", cutoff), Integer.class);
        if (count != null && count > 0) {
            throw new SmsDeliveryException("SMS_RATE_LIMITED");
        }
    }

    public long recordDelivered(String telephone, String purpose, String provider, String code,
                                String providerMessageId, Clock clock) {
        String status = "SANDBOX".equals(provider) ? "SANDBOX_DELIVERED" : "DELIVERED";
        return insert(telephone, purpose, provider, code, providerMessageId, status, clock);
    }

    public long recordFailed(String telephone, String purpose, String provider, String code, Clock clock) {
        return insert(telephone, purpose, provider, code, null, "FAILED", clock);
    }

    private long insert(String telephone, String purpose, String provider, String code,
                        String providerMessageId, String status, Clock clock) {
        String salt = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime now = LocalDateTime.now(clock);
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("telephone", telephone)
                .addValue("purpose", purpose)
                .addValue("provider", provider)
                .addValue("hash", sha256(salt + code))
                .addValue("salt", salt)
                .addValue("status", status)
                .addValue("messageId", providerMessageId)
                .addValue("expires", now.plusMinutes(5))
                .addValue("created", now);
        jdbc.update("""
                insert into ec_sms_delivery(
                    telephone,purpose,provider,code_hash,code_salt,status,provider_message_id,
                    expires_at,created_at)
                values(:telephone,:purpose,:provider,:hash,:salt,:status,:messageId,:expires,:created)
                """, parameters, key, new String[]{"id"});
        Number id = key.getKey();
        if (id == null) {
            throw new IllegalStateException("SMS_DELIVERY_ID_MISSING");
        }
        return id.longValue();
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
