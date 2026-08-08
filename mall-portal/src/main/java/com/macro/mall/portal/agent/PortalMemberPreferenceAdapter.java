package com.macro.mall.portal.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import com.macro.mall.agent.domain.port.PreferenceCachePort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.sql.DataSource;
import org.springframework.context.annotation.Profile;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@Profile("!local")
public class PortalMemberPreferenceAdapter implements MemberPreferencePort {

    private static final Set<String> KEYS = Set.of("brandIds", "categoryIds", "typicalBudget", "attributes");
    private static final Set<String> ATTRIBUTE_KEYS = Set.of("color", "size", "material", "style", "specification");
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);
    private final NamedParameterJdbcTemplate jdbc;
    private final PreferenceCachePort cache;
    private final Clock clock;
    private final Counter unknownRows;
    private final ObjectMapper json = new ObjectMapper();

    public PortalMemberPreferenceAdapter(DataSource source, PreferenceCachePort cache, Clock clock) {
        this(source, cache, clock, new SimpleMeterRegistry());
    }

    @Autowired
    public PortalMemberPreferenceAdapter(DataSource source, PreferenceCachePort cache, Clock clock,
                                         MeterRegistry meters) {
        this.jdbc = new NamedParameterJdbcTemplate(source);
        this.cache = cache;
        this.clock = clock;
        this.unknownRows = meters.counter("agent.preference.storage.unknown");
    }

    @Override
    public MemberPreferences findAuthorizedPreferences(long memberId) {
        requireMember(memberId);
        Optional<MemberPreferences> cached = cache.get(memberId);
        if (cached.isPresent()) {
            return cached.get();
        }
        List<Map.Entry<String, String>> rows = jdbc.query(
                "SELECT preference_key,value_json FROM ai_user_memory "
                        + "WHERE member_id=:member AND deleted_at IS NULL "
                        + "AND (expires_at IS NULL OR expires_at>:now)",
                Map.of("member", memberId, "now", clock.instant()),
                (rs, row) -> Map.entry(rs.getString(1), rs.getString(2)));
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, String> row : rows) {
            if (KEYS.contains(row.getKey())) {
                values.put(row.getKey(), row.getValue());
            } else {
                unknownRows.increment();
            }
        }
        MemberPreferences result = decode(values);
        cache.put(memberId, result, CACHE_TTL);
        return result;
    }

    @Override
    @Transactional
    public void replaceAuthorizedPreferences(long memberId, MemberPreferences preferences) {
        requireMember(memberId);
        MemberPreferences canonical = validate(preferences);
        Instant now = clock.instant();
        jdbc.update("UPDATE ai_user_memory SET deleted_at=:now "
                        + "WHERE member_id=:member AND deleted_at IS NULL",
                Map.of("now", now, "member", memberId));
        Map<String, String> encoded = encode(canonical);
        List<MapSqlParameterSource> batch = new ArrayList<>();
        encoded.forEach((key, value) -> batch.add(new MapSqlParameterSource()
                .addValue("member", memberId).addValue("key", key).addValue("value", value)
                .addValue("consent", "v1").addValue("created", now)));
        jdbc.batchUpdate("INSERT INTO ai_user_memory(member_id,preference_key,value_json,"
                        + "consent_version,created_at) VALUES(:member,:key,:value,:consent,:created)",
                batch.toArray(MapSqlParameterSource[]::new));
        evictAfterCommit(memberId);
    }

    @Override
    @Transactional
    public void clear(long memberId) {
        requireMember(memberId);
        jdbc.update("UPDATE ai_user_memory SET deleted_at=:now "
                        + "WHERE member_id=:member AND deleted_at IS NULL",
                Map.of("now", clock.instant(), "member", memberId));
        evictAfterCommit(memberId);
    }

    private MemberPreferences validate(MemberPreferences input) {
        if (input == null || input.brandIds() == null || input.categoryIds() == null
                || input.attributes() == null || input.brandIds().size() > 50
                || input.categoryIds().size() > 50 || input.attributes().size() > 5
                || input.brandIds().stream().anyMatch(id -> id == null || id < 1)
                || input.categoryIds().stream().anyMatch(id -> id == null || id < 1)
                || input.typicalBudget() != null && input.typicalBudget().signum() < 0
                || !ATTRIBUTE_KEYS.containsAll(input.attributes().keySet())
                || input.attributes().entrySet().stream().anyMatch(entry -> entry.getValue() == null
                        || entry.getValue().isBlank() || entry.getValue().length() > 80)) {
            throw new IllegalArgumentException("INVALID_PREFERENCES");
        }
        return new MemberPreferences(immutableSortedSet(input.brandIds()),
                immutableSortedSet(input.categoryIds()), input.typicalBudget(),
                Collections.unmodifiableMap(new LinkedHashMap<>(new TreeMap<>(input.attributes()))));
    }

    private Map<String, String> encode(MemberPreferences preferences) {
        try {
            Map<String, String> result = new LinkedHashMap<>();
            result.put("brandIds", json.writeValueAsString(new TreeSet<>(preferences.brandIds())));
            result.put("categoryIds", json.writeValueAsString(new TreeSet<>(preferences.categoryIds())));
            result.put("typicalBudget", preferences.typicalBudget() == null ? "null"
                    : json.writeValueAsString(preferences.typicalBudget()));
            result.put("attributes", json.writeValueAsString(new TreeMap<>(preferences.attributes())));
            return result;
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("PREFERENCE_DATA_INVALID");
        }
    }

    private MemberPreferences decode(Map<String, String> values) {
        try {
            Set<Long> brands = ids(values.get("brandIds"));
            Set<Long> categories = ids(values.get("categoryIds"));
            BigDecimal budget = decimal(values.get("typicalBudget"));
            Map<String, String> attributes = attributes(values.get("attributes"));
            return validate(new MemberPreferences(brands, categories, budget, attributes));
        } catch (RuntimeException | JsonProcessingException failure) {
            throw new IllegalStateException("PREFERENCE_DATA_INVALID");
        }
    }

    private Set<Long> ids(String raw) throws JsonProcessingException {
        if (raw == null) return Set.of();
        JsonNode node = json.readTree(raw);
        if (!(node instanceof ArrayNode array)) throw new IllegalArgumentException();
        TreeSet<Long> result = new TreeSet<>();
        for (JsonNode id : array) {
            if (!id.isIntegralNumber() || !id.canConvertToLong()) {
                throw new IllegalArgumentException();
            }
            result.add(id.longValue());
        }
        return Collections.unmodifiableSet(new LinkedHashSet<>(result));
    }

    private BigDecimal decimal(String raw) throws JsonProcessingException {
        if (raw == null) return null;
        JsonNode node = json.readTree(raw);
        if (node == null || node.isNull()) return null;
        if (!node.isNumber()) throw new IllegalArgumentException();
        return node.decimalValue();
    }

    private Map<String, String> attributes(String raw) throws JsonProcessingException {
        if (raw == null) return Map.of();
        JsonNode node = json.readTree(raw);
        if (!(node instanceof ObjectNode object)) throw new IllegalArgumentException();
        TreeMap<String, String> result = new TreeMap<>();
        object.fields().forEachRemaining(entry -> {
            if (!entry.getValue().isTextual()) throw new IllegalArgumentException();
            result.put(entry.getKey(), entry.getValue().textValue());
        });
        return Collections.unmodifiableMap(new LinkedHashMap<>(result));
    }

    private void evictAfterCommit(long memberId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { cache.evict(memberId); }
            });
        } else {
            cache.evict(memberId);
        }
    }

    private static void requireMember(long memberId) {
        if (memberId < 1) throw new IllegalArgumentException("INVALID_MEMBER");
    }

    private static Set<Long> immutableSortedSet(Set<Long> values) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(new TreeSet<>(values)));
    }
}
