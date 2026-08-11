package com.macro.mall.portal.service.impl;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.service.UmsMemberCacheService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Profile("enterprise-local")
public class MySqlUmsMemberCacheService implements UmsMemberCacheService {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final PasswordEncoder passwords;
    private final Clock clock;

    public MySqlUmsMemberCacheService(DataSource dataSource, PasswordEncoder passwords, Clock clock) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.passwords = passwords;
        this.clock = clock;
    }

    @Override
    public void delMember(Long memberId) {
        // Enterprise-local reads members from MySQL directly; no secondary member cache exists.
    }

    @Override
    public UmsMember getMember(String username) {
        return null;
    }

    @Override
    public void setMember(UmsMember member) {
        // Intentionally uncached so MySQL remains the only runtime source of truth.
    }

    @Override
    public void setAuthCode(String telephone, String authCode) {
        if (telephone == null || !telephone.matches("1[3-9]\\d{9}")
                || authCode == null || !authCode.matches("\\d{6}")) {
            throw new IllegalArgumentException("INVALID_AUTH_CODE_INPUT");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        jdbc.update("""
                insert into ec_member_auth_code(telephone,code_hash,expires_at,created_at,updated_at)
                values(?,?,?,?,?) as incoming
                on duplicate key update code_hash=incoming.code_hash,expires_at=incoming.expires_at,
                    created_at=incoming.created_at,updated_at=incoming.updated_at
                """, telephone, passwords.encode(authCode), now.plusMinutes(5), now, now);
    }

    @Override
    public String getAuthCode(String telephone) {
        return null;
    }

    @Override
    public boolean verifyAuthCode(String telephone, String authCode) {
        if (telephone == null || authCode == null) {
            return false;
        }
        return Boolean.TRUE.equals(transactions.execute(status -> {
            List<AuthCodeRow> rows = jdbc.query("""
                    select code_hash,expires_at from ec_member_auth_code where telephone=? for update
                    """, (rs, rowNum) -> new AuthCodeRow(
                    rs.getString("code_hash"), rs.getObject("expires_at", LocalDateTime.class)), telephone);
            if (rows.isEmpty()) {
                return false;
            }
            AuthCodeRow row = rows.get(0);
            if (!LocalDateTime.now(clock).isBefore(row.expiresAt())) {
                jdbc.update("delete from ec_member_auth_code where telephone=?", telephone);
                return false;
            }
            if (!passwords.matches(authCode, row.hash())) {
                return false;
            }
            jdbc.update("delete from ec_member_auth_code where telephone=?", telephone);
            return true;
        }));
    }

    private record AuthCodeRow(String hash, LocalDateTime expiresAt) {
    }
}
