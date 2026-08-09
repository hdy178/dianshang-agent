package com.macro.mall.portal.provider;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;

@Service
public class SandboxSmsProvider {
    private static final List<String> PURPOSES = List.of("REGISTER", "RESET_PASSWORD", "LOGIN");

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final boolean exposeCode;

    public SandboxSmsProvider(DataSource dataSource,
                              Clock clock,
                              @Value("${mall.sms.expose-code:false}") boolean exposeCode) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
        this.clock = clock;
        this.exposeCode = exposeCode;
    }

    public SmsDelivery sendVerificationCode(String telephone, String code, String purpose) {
        if (telephone == null || !telephone.matches("1[3-9]\\d{9}")) {
            throw new IllegalArgumentException("INVALID_TELEPHONE");
        }
        if (code == null || !code.matches("\\d{6}")) {
            throw new IllegalArgumentException("INVALID_VERIFICATION_CODE");
        }
        String normalizedPurpose = purpose == null ? "" : purpose.toUpperCase();
        if (!PURPOSES.contains(normalizedPurpose)) {
            throw new IllegalArgumentException("INVALID_SMS_PURPOSE");
        }
        String salt = UUID.randomUUID().toString().replace("-", "");
        String codeHash = sha256(salt + code);
        LocalDateTime now = LocalDateTime.now(clock);
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("telephone", telephone)
                .addValue("purpose", normalizedPurpose)
                .addValue("hash", codeHash)
                .addValue("salt", salt)
                .addValue("expires", now.plusMinutes(5))
                .addValue("created", now);
        jdbc.update("""
                insert into ec_sms_delivery(
                    telephone,purpose,provider,code_hash,code_salt,status,expires_at,created_at)
                values(:telephone,:purpose,'SANDBOX',:hash,:salt,'SANDBOX_DELIVERED',:expires,:created)
                """, parameters, key, new String[]{"id"});
        Number id = key.getKey();
        if (id == null) {
            throw new IllegalStateException("SMS_DELIVERY_ID_MISSING");
        }
        return new SmsDelivery(id.longValue(), telephone, normalizedPurpose,
                "SANDBOX_DELIVERED", exposeCode ? code : null);
    }

    public boolean exposesCode() {
        return exposeCode;
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public record SmsDelivery(long deliveryId, String telephone, String purpose,
                              String status, String clientCode) {
    }
}
