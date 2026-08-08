package com.macro.mall.portal.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.port.PreferenceCachePort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class RedisPreferenceCacheAdapter implements PreferenceCachePort {

    private static final String PREFIX = "agent:preference:";
    private static final Set<String> ATTRIBUTES = Set.of("color", "size", "material", "style", "specification");
    private final StringRedisTemplate redis;
    private final Counter errors;
    private final ObjectMapper json = new ObjectMapper();

    public RedisPreferenceCacheAdapter(StringRedisTemplate redis, MeterRegistry meters) {
        this.redis = redis;
        this.errors = meters.counter("agent.preference.cache.errors");
    }

    @Override
    public Optional<MemberPreferences> get(long memberId) {
        requireMember(memberId);
        try {
            String raw = redis.opsForValue().get(key(memberId));
            return raw == null ? Optional.empty() : Optional.of(decode(raw));
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException failure) {
            errors.increment();
            return Optional.empty();
        }
    }

    @Override
    public void put(long memberId, MemberPreferences preferences, Duration ttl) {
        requireMember(memberId);
        if (preferences == null || ttl == null || ttl.isZero() || ttl.isNegative()
                || ttl.getNano() != 0) {
            throw new IllegalArgumentException("INVALID_CACHE_ENTRY");
        }
        try {
            redis.opsForValue().set(key(memberId), encode(preferences), ttl.getSeconds(), TimeUnit.SECONDS);
        } catch (RuntimeException failure) {
            errors.increment();
        }
    }

    @Override
    public void evict(long memberId) {
        requireMember(memberId);
        try {
            redis.delete(key(memberId));
        } catch (RuntimeException failure) {
            errors.increment();
        }
    }

    private String encode(MemberPreferences preferences) {
        try {
            ObjectNode root = json.createObjectNode();
            ArrayNode brands = root.putArray("brandIds");
            new TreeSet<>(preferences.brandIds()).forEach(brands::add);
            ArrayNode categories = root.putArray("categoryIds");
            new TreeSet<>(preferences.categoryIds()).forEach(categories::add);
            if (preferences.typicalBudget() == null) root.putNull("typicalBudget");
            else root.put("typicalBudget", preferences.typicalBudget());
            ObjectNode attributes = root.putObject("attributes");
            new TreeMap<>(preferences.attributes()).forEach(attributes::put);
            return json.writeValueAsString(root);
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalArgumentException("INVALID_CACHE_ENTRY");
        }
    }

    private MemberPreferences decode(String raw) throws com.fasterxml.jackson.core.JsonProcessingException {
        JsonNode node = json.readTree(raw);
        if (!(node instanceof ObjectNode object) || object.size() != 4
                || !object.has("brandIds") || !object.has("categoryIds")
                || !object.has("typicalBudget") || !object.has("attributes")) {
            throw new IllegalArgumentException("INVALID_CACHE_ENTRY");
        }
        Set<Long> brands = ids(object.get("brandIds"));
        Set<Long> categories = ids(object.get("categoryIds"));
        JsonNode budgetNode = object.get("typicalBudget");
        BigDecimal budget = budgetNode.isNull() ? null : budgetNode.decimalValue();
        if (budget != null && (!budgetNode.isNumber() || budget.signum() < 0)) throw new IllegalArgumentException();
        if (!(object.get("attributes") instanceof ObjectNode attrs)) throw new IllegalArgumentException();
        TreeMap<String, String> attributes = new TreeMap<>();
        attrs.fields().forEachRemaining(entry -> {
            if (!ATTRIBUTES.contains(entry.getKey()) || !entry.getValue().isTextual()) throw new IllegalArgumentException();
            attributes.put(entry.getKey(), entry.getValue().textValue());
        });
        return new MemberPreferences(brands, categories, budget, Map.copyOf(attributes));
    }

    private Set<Long> ids(JsonNode node) {
        if (!(node instanceof ArrayNode array)) throw new IllegalArgumentException();
        TreeSet<Long> ids = new TreeSet<>();
        for (JsonNode value : array) {
            if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 1) {
                throw new IllegalArgumentException();
            }
            ids.add(value.longValue());
        }
        return Set.copyOf(ids);
    }

    private static String key(long memberId) { return PREFIX + memberId; }
    private static void requireMember(long memberId) {
        if (memberId < 1) throw new IllegalArgumentException("INVALID_MEMBER");
    }
}
