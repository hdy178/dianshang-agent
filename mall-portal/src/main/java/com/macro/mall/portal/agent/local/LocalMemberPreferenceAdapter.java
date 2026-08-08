package com.macro.mall.portal.agent.local;

import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class LocalMemberPreferenceAdapter implements MemberPreferencePort {

    private static final Duration CACHE_TTL = Duration.ofMinutes(15);
    private static final int MAX_MEMBERS = 1_000;
    private static final Set<String> ATTRIBUTE_KEYS = Set.of(
            "color", "size", "material", "style", "specification");
    private final ConcurrentHashMap<Long, MemberPreferences> values = new ConcurrentHashMap<>();
    private final LocalPreferenceCacheAdapter cache;

    public LocalMemberPreferenceAdapter(LocalPreferenceCacheAdapter cache) {
        this.cache = java.util.Objects.requireNonNull(cache, "cache");
    }

    @Override
    public MemberPreferences findAuthorizedPreferences(long memberId) {
        requireMember(memberId);
        return cache.get(memberId).orElseGet(() -> {
            MemberPreferences result = LocalPreferenceCacheAdapter.copy(
                    values.getOrDefault(memberId, MemberPreferences.empty()));
            cache.put(memberId, result, CACHE_TTL);
            return result;
        });
    }

    @Override
    public void replaceAuthorizedPreferences(long memberId, MemberPreferences preferences) {
        requireMember(memberId);
        MemberPreferences copy = validate(preferences);
        synchronized (values) {
            if (!values.containsKey(memberId) && values.size() >= MAX_MEMBERS) {
                throw new IllegalStateException("LOCAL_PREFERENCE_CAPACITY_EXCEEDED");
            }
            values.put(memberId, copy);
        }
        cache.evict(memberId);
    }

    @Override
    public void clear(long memberId) {
        requireMember(memberId);
        values.remove(memberId);
        cache.evict(memberId);
    }

    private static MemberPreferences validate(MemberPreferences preferences) {
        MemberPreferences copy = LocalPreferenceCacheAdapter.copy(preferences);
        if (copy.brandIds().size() > 50 || copy.categoryIds().size() > 50
                || copy.attributes().size() > 5
                || copy.brandIds().stream().anyMatch(id -> id == null || id < 1)
                || copy.categoryIds().stream().anyMatch(id -> id == null || id < 1)
                || copy.typicalBudget() != null && copy.typicalBudget().signum() < 0
                || !ATTRIBUTE_KEYS.containsAll(copy.attributes().keySet())
                || copy.attributes().entrySet().stream().anyMatch(entry -> entry.getKey() == null
                        || entry.getKey().isBlank() || entry.getValue() == null
                        || entry.getValue().isBlank() || entry.getValue().length() > 80)) {
            throw new IllegalArgumentException("INVALID_PREFERENCES");
        }
        return copy;
    }

    private static void requireMember(long memberId) {
        if (memberId < 1) throw new IllegalArgumentException("INVALID_MEMBER");
    }
}
