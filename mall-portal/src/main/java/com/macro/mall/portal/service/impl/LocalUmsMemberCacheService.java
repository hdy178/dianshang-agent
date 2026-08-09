package com.macro.mall.portal.service.impl;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.service.UmsMemberCacheService;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** Local development cache used when Redis is intentionally disabled. */
@Service
@Profile("local")
public class LocalUmsMemberCacheService implements UmsMemberCacheService {
    private static final long AUTH_CODE_TTL_SECONDS = 90;
    private final Clock clock;
    private final Map<String, Entry<String>> authCodes = new ConcurrentHashMap<>();
    private final Map<String, Entry<UmsMember>> members = new ConcurrentHashMap<>();

    public LocalUmsMemberCacheService(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void delMember(Long memberId) {
        members.entrySet().removeIf(entry -> entry.getValue().value().getId().equals(memberId));
    }

    @Override
    public UmsMember getMember(String username) {
        Entry<UmsMember> entry = members.get(username);
        return entry != null && !entry.expired(clock.instant()) ? entry.value() : null;
    }

    @Override
    public void setMember(UmsMember member) {
        members.put(member.getUsername(), new Entry<>(member, clock.instant().plusSeconds(86400)));
    }

    @Override
    public void setAuthCode(String telephone, String authCode) {
        authCodes.put(telephone, new Entry<>(authCode, clock.instant().plusSeconds(AUTH_CODE_TTL_SECONDS)));
    }

    @Override
    public String getAuthCode(String telephone) {
        Entry<String> entry = authCodes.get(telephone);
        if (entry == null || entry.expired(clock.instant())) {
            authCodes.remove(telephone, entry);
            return null;
        }
        return entry.value();
    }

    @Override
    public boolean verifyAuthCode(String telephone, String authCode) {
        String expected = getAuthCode(telephone);
        if (expected == null || !expected.equals(authCode)) {
            return false;
        }
        authCodes.remove(telephone);
        return true;
    }

    private record Entry<T>(T value, Instant expiresAt) {
        boolean expired(Instant now) {
            return !now.isBefore(expiresAt);
        }
    }
}
