package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import java.time.Duration;
import java.util.Optional;

public interface PreferenceCachePort {

    Optional<MemberPreferences> get(long memberId);

    void put(long memberId, MemberPreferences preferences, Duration ttl);

    void evict(long memberId);
}
