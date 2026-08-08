package com.macro.mall.portal.agent.local;

import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.port.PreferenceCachePort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

public final class LocalPreferenceCacheAdapter implements PreferenceCachePort {

    private static final int MAX_MEMBERS = 1_000;
    private final ConcurrentHashMap<Long, Entry> entries = new ConcurrentHashMap<>();
    private final Clock clock;

    public LocalPreferenceCacheAdapter(Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Optional<MemberPreferences> get(long memberId) {
        requireMember(memberId);
        Entry entry = entries.get(memberId);
        if (entry == null) return Optional.empty();
        if (!entry.expiresAt().isAfter(clock.instant())) {
            entries.remove(memberId, entry);
            return Optional.empty();
        }
        return Optional.of(copy(entry.preferences()));
    }

    @Override
    public void put(long memberId, MemberPreferences preferences, Duration ttl) {
        requireMember(memberId);
        if (preferences == null || ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("INVALID_CACHE_ENTRY");
        }
        synchronized (entries) {
            if (!entries.containsKey(memberId) && entries.size() >= MAX_MEMBERS) {
                throw new IllegalStateException("LOCAL_CACHE_CAPACITY_EXCEEDED");
            }
            entries.put(memberId, new Entry(copy(preferences), clock.instant().plus(ttl)));
        }
    }

    @Override
    public void evict(long memberId) {
        requireMember(memberId);
        entries.remove(memberId);
    }

    static MemberPreferences copy(MemberPreferences value) {
        if (value == null || value.brandIds() == null || value.categoryIds() == null
                || value.attributes() == null
                || value.brandIds().stream().anyMatch(java.util.Objects::isNull)
                || value.categoryIds().stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("INVALID_PREFERENCES");
        }
        return new MemberPreferences(
                Collections.unmodifiableSet(new LinkedHashSet<>(new TreeSet<>(value.brandIds()))),
                Collections.unmodifiableSet(new LinkedHashSet<>(new TreeSet<>(value.categoryIds()))),
                value.typicalBudget(),
                Collections.unmodifiableMap(new LinkedHashMap<>(new TreeMap<>(value.attributes()))));
    }

    private static void requireMember(long memberId) {
        if (memberId < 1) throw new IllegalArgumentException("INVALID_MEMBER");
    }

    private record Entry(MemberPreferences preferences, Instant expiresAt) {
    }
}
