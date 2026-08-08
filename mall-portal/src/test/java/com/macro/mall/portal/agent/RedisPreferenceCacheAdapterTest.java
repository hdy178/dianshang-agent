package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class RedisPreferenceCacheAdapterTest {

    private StringRedisTemplate redis;
    private ValueOperations<String, String> values;
    private SimpleMeterRegistry meters;
    private RedisPreferenceCacheAdapter adapter;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        meters = new SimpleMeterRegistry();
        adapter = new RedisPreferenceCacheAdapter(redis, meters);
    }

    @Test
    void usesExactNamespaceTypedJsonAndTtlSeconds() {
        MemberPreferences preferences = new MemberPreferences(Set.of(1L), Set.of(2L),
                new BigDecimal("88.00"), Map.of("style", "minimal"));

        adapter.put(42L, preferences, Duration.ofMinutes(15));

        verify(values).set(org.mockito.ArgumentMatchers.eq("agent:preference:42"),
                org.mockito.ArgumentMatchers.contains("brandIds"),
                org.mockito.ArgumentMatchers.eq(900L), org.mockito.ArgumentMatchers.eq(TimeUnit.SECONDS));
    }

    @Test
    void typedPayloadRoundTripsWithoutArbitraryTypeMetadata() {
        when(values.get("agent:preference:42")).thenReturn("{\"brandIds\":[1],"
                + "\"categoryIds\":[2],\"typicalBudget\":88.00,"
                + "\"attributes\":{\"style\":\"minimal\"}}");

        MemberPreferences restored = adapter.get(42L).orElseThrow();

        assertThat(restored.brandIds()).containsExactly(1L);
        assertThat(restored.categoryIds()).containsExactly(2L);
        assertThat(restored.typicalBudget()).isEqualByComparingTo("88.00");
        assertThat(restored.attributes()).containsEntry("style", "minimal");
    }

    @Test
    void corruptAndRuntimeFailuresAreMissOrNoopAndMetered() {
        when(values.get("agent:preference:42")).thenReturn("[\"java.lang.Runtime\"]")
                .thenThrow(new RuntimeException("redis down"));

        assertThat(adapter.get(42L)).isEmpty();
        assertThat(adapter.get(42L)).isEmpty();
        assertThat(meters.counter("agent.preference.cache.errors").count()).isEqualTo(2);
    }

    @Test
    void evictFailureDoesNotFailRequestButErrorIsNotSwallowed() {
        doThrow(new RuntimeException("redis down")).when(redis).delete("agent:preference:42");
        adapter.evict(42L);
        assertThat(meters.counter("agent.preference.cache.errors").count()).isEqualTo(1);

        doThrow(new AssertionError("fatal")).when(redis).delete("agent:preference:43");
        assertThatThrownBy(() -> adapter.evict(43L)).isInstanceOf(AssertionError.class);
    }

    @Test
    void putFailureIsNoopAndInvalidTtlIsRejected() {
        MemberPreferences preferences = MemberPreferences.empty();
        doThrow(new RuntimeException("redis down")).when(values).set(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.eq(TimeUnit.SECONDS));

        adapter.put(42L, preferences, Duration.ofSeconds(30));
        assertThat(meters.counter("agent.preference.cache.errors").count()).isEqualTo(1);
        assertThatThrownBy(() -> adapter.put(42L, preferences, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cacheRejectsFractionalIdsInsteadOfTruncatingThem() {
        when(values.get("agent:preference:42")).thenReturn("{\"brandIds\":[1.5],"
                + "\"categoryIds\":[],\"typicalBudget\":null,\"attributes\":{}}");

        assertThat(adapter.get(42L)).isEmpty();
        assertThat(meters.counter("agent.preference.cache.errors").count()).isEqualTo(1);
    }
}
