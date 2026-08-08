package com.macro.mall.agent.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
final class JdbcJsonCodec {

    private static final Set<String> TYPE_METADATA = Set.of(
            "@class", "@type", "_class", "_type", "javaClass");
    private static final Pattern EMAIL = Pattern.compile(
            "(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bbearer\\s+\\S+");
    private static final Pattern SENSITIVE_MARKER = Pattern.compile(
            "(?i)\\b(api[ _-]*key|authorization|client[ _-]*secret|secret|password|"
                    + "access[ _-]*token|token|prompt|reasoning|chain[ _-]*of[ _-]*thought|"
                    + "c[. _-]*o[. _-]*t)"
                    + "\\b");
    private static final AuditField POSITIVE_ID = AuditField.integer(1L, Long.MAX_VALUE);
    private static final AuditField NON_NEGATIVE_INTEGER =
            AuditField.integer(0L, Long.MAX_VALUE);
    private static final Map<String, AuditField> CART_SCHEMA = Map.of(
            "productId", POSITIVE_ID,
            "skuId", POSITIVE_ID,
            "quantity", AuditField.integer(1L, 5L),
            "payloadHash", AuditField.safeString(64));
    private static final Map<String, AuditField> PREFERENCE_RESULT_SCHEMA = Map.of(
            "count", NON_NEGATIVE_INTEGER,
            "brandCount", NON_NEGATIVE_INTEGER,
            "categoryCount", NON_NEGATIVE_INTEGER,
            "attributeCount", NON_NEGATIVE_INTEGER);
    private static final Map<String, AuditField> PRODUCT_ITEM_SCHEMA = Map.ofEntries(
            Map.entry("productId", POSITIVE_ID),
            Map.entry("skuId", POSITIVE_ID),
            Map.entry("name", AuditField.safeString(200)),
            Map.entry("price", AuditField.nonNegativeNumber()),
            Map.entry("originalAmount", AuditField.nonNegativeNumber()),
            Map.entry("payableAmount", AuditField.nonNegativeNumber()),
            Map.entry("count", NON_NEGATIVE_INTEGER),
            Map.entry("resultCount", NON_NEGATIVE_INTEGER),
            Map.entry("stock", NON_NEGATIVE_INTEGER),
            Map.entry("inStock", AuditField.bool()));
    private static final Map<String, AuditField> PRODUCT_RESULT_SCHEMA = Map.ofEntries(
            Map.entry("products", AuditField.objectArray(PRODUCT_ITEM_SCHEMA, 20)),
            Map.entry("items", AuditField.objectArray(PRODUCT_ITEM_SCHEMA, 20)),
            Map.entry("productId", POSITIVE_ID),
            Map.entry("skuId", POSITIVE_ID),
            Map.entry("name", AuditField.safeString(200)),
            Map.entry("price", AuditField.nonNegativeNumber()),
            Map.entry("originalAmount", AuditField.nonNegativeNumber()),
            Map.entry("payableAmount", AuditField.nonNegativeNumber()),
            Map.entry("count", NON_NEGATIVE_INTEGER),
            Map.entry("resultCount", NON_NEGATIVE_INTEGER),
            Map.entry("stock", NON_NEGATIVE_INTEGER),
            Map.entry("inStock", AuditField.bool()));
    private static final Map<String, AuditField> SEARCH_ARGUMENT_SCHEMA = Map.ofEntries(
            Map.entry("keyword", AuditField.safeString(200)),
            Map.entry("categoryId", POSITIVE_ID),
            Map.entry("brandId", POSITIVE_ID),
            Map.entry("minPrice", AuditField.nonNegativeNumber()),
            Map.entry("maxPrice", AuditField.nonNegativeNumber()),
            Map.entry("sort", AuditField.safeString(40)),
            Map.entry("page", AuditField.integer(0L, 10_000L)),
            Map.entry("pageSize", AuditField.integer(1L, 100L)));
    private static final Map<String, AuditField> DETAIL_ARGUMENT_SCHEMA = Map.of(
            "productIds", AuditField.positiveIdArray(20),
            "skuIds", AuditField.positiveIdArray(20),
            "dimensions", AuditField.safeStringArray(20, 64));
    private static final Map<String, AuditField> COMPARE_ARGUMENT_SCHEMA = Map.of(
            "productIds", AuditField.positiveIdArray(4),
            "dimensions", AuditField.safeStringArray(20, 64));
    private static final Map<String, AuditField> PROMOTION_ARGUMENT_SCHEMA = Map.of(
            "productId", POSITIVE_ID,
            "skuId", POSITIVE_ID,
            "quantity", AuditField.integer(1L, 5L));

    private final ObjectMapper mapper = new ObjectMapper();

    String writeMap(Map<String, ?> value) {
        try {
            return mapper.writeValueAsString(value == null ? Map.of() : value);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("JSON value cannot be encoded", exception);
        }
    }

    Map<String, Object> readMap(String value) {
        if (value == null || value.isBlank()) {
            return Map.of();
        }
        try {
            JsonNode root = mapper.readTree(value);
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException("JSON object required");
            }
            return Map.copyOf(toPlainMap((ObjectNode) root));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid JSON object", exception);
        }
    }

    String writeAudit(String toolName, String json, boolean result) {
        Map<String, AuditField> schema = schemaFor(toolName, result);
        if (schema.isEmpty() || json == null || json.isBlank()) {
            return "{}";
        }
        try {
            JsonNode root = mapper.readTree(json);
            if (root == null || !root.isObject()) {
                return "{}";
            }
            JsonNode projected = projectObject((ObjectNode) root, schema);
            return mapper.writeValueAsString(projected);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid tool audit JSON", exception);
        }
    }

    private Map<String, AuditField> schemaFor(String toolName, boolean result) {
        if ("prepareAddToCart".equals(toolName)) {
            return CART_SCHEMA;
        }
        if ("getMemberPreferences".equals(toolName)) {
            return result ? PREFERENCE_RESULT_SCHEMA : Map.of();
        }
        if (result && Set.of("searchProducts", "getProductDetails", "compareProducts",
                "calculateBestPromotion").contains(toolName)) {
            return PRODUCT_RESULT_SCHEMA;
        }
        if ("searchProducts".equals(toolName)) {
            return SEARCH_ARGUMENT_SCHEMA;
        }
        if ("getProductDetails".equals(toolName)) {
            return DETAIL_ARGUMENT_SCHEMA;
        }
        if ("compareProducts".equals(toolName)) {
            return COMPARE_ARGUMENT_SCHEMA;
        }
        if ("calculateBestPromotion".equals(toolName)) {
            return PROMOTION_ARGUMENT_SCHEMA;
        }
        return Map.of();
    }

    private ObjectNode projectObject(ObjectNode source, Map<String, AuditField> schema) {
        ObjectNode target = mapper.createObjectNode();
        for (Map.Entry<String, AuditField> entry : schema.entrySet()) {
            JsonNode value = source.get(entry.getKey());
            JsonNode projected = projectValue(value, entry.getValue());
            if (projected != null) {
                target.set(entry.getKey(), projected);
            }
        }
        return target;
    }

    private JsonNode projectValue(JsonNode value, AuditField field) {
        if (value == null || value.isNull()) {
            return null;
        }
        return switch (field.kind()) {
            case INTEGER -> projectInteger(value, field.minimum(), field.maximum());
            case NON_NEGATIVE_NUMBER -> value.isNumber() && value.decimalValue().signum() >= 0
                    ? value.deepCopy() : null;
            case BOOLEAN -> value.isBoolean() ? value.deepCopy() : null;
            case SAFE_STRING -> isSafeText(value, field.maxLength()) ? value.deepCopy() : null;
            case POSITIVE_ID_ARRAY -> projectPositiveIdArray(value, field.maxItems());
            case SAFE_STRING_ARRAY -> projectSafeStringArray(
                    value, field.maxItems(), field.maxLength());
            case OBJECT_ARRAY -> projectObjectArray(value, field.nestedSchema(), field.maxItems());
        };
    }

    private JsonNode projectInteger(JsonNode value, long minimum, long maximum) {
        if (!value.isIntegralNumber() || !value.canConvertToLong()) {
            return null;
        }
        long number = value.longValue();
        return number >= minimum && number <= maximum ? value.deepCopy() : null;
    }

    private JsonNode projectPositiveIdArray(JsonNode value, int maxItems) {
        if (!value.isArray()) {
            return null;
        }
        ArrayNode target = mapper.createArrayNode();
        for (JsonNode item : value) {
            JsonNode projected = projectInteger(item, 1L, Long.MAX_VALUE);
            if (projected != null && target.size() < maxItems) {
                target.add(projected);
            }
        }
        return target;
    }

    private JsonNode projectSafeStringArray(JsonNode value, int maxItems, int maxLength) {
        if (!value.isArray()) {
            return null;
        }
        ArrayNode target = mapper.createArrayNode();
        for (JsonNode item : value) {
            if (isSafeText(item, maxLength) && target.size() < maxItems) {
                target.add(item.textValue());
            }
        }
        return target;
    }

    private JsonNode projectObjectArray(JsonNode value, Map<String, AuditField> schema,
                                        int maxItems) {
        if (!value.isArray()) {
            return null;
        }
        ArrayNode target = mapper.createArrayNode();
        for (JsonNode item : value) {
            if (item.isObject() && target.size() < maxItems) {
                ObjectNode projected = projectObject((ObjectNode) item, schema);
                if (!projected.isEmpty()) {
                    target.add(projected);
                }
            }
        }
        return target;
    }

    private boolean isSafeText(JsonNode value, int maxLength) {
        if (!value.isTextual()) {
            return false;
        }
        String text = value.textValue();
        if (text.isBlank() || text.length() > maxLength
                || text.codePoints().anyMatch(Character::isISOControl)) {
            return false;
        }
        return !EMAIL.matcher(text).find()
                && !BEARER.matcher(text).find()
                && !SENSITIVE_MARKER.matcher(text).find();
    }

    private Map<String, Object> toPlainMap(ObjectNode node) {
        Map<String, Object> value = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> field : node.properties()) {
            if (!TYPE_METADATA.contains(field.getKey()) && !isSensitiveKey(field.getKey())) {
                Object plainValue = toPlainValue(field.getValue());
                if (plainValue != null) {
                    value.put(field.getKey(), plainValue);
                }
            }
        }
        return value;
    }

    private Object toPlainValue(JsonNode node) {
        if (node.isObject()) {
            return Map.copyOf(toPlainMap((ObjectNode) node));
        }
        if (node.isArray()) {
            return arrayValues((ArrayNode) node);
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isIntegralNumber()) {
            if (node.canConvertToInt()) {
                return node.intValue();
            }
            return node.longValue();
        }
        if (node.isFloatingPointNumber()) {
            return node.decimalValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return null;
    }

    private List<Object> arrayValues(ArrayNode node) {
        return node.valueStream().map(this::toPlainValue).toList();
    }

    private boolean isSensitiveKey(String key) {
        String normalized = key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        return normalized.contains("apikey")
                || normalized.contains("authorization")
                || normalized.contains("secret")
                || normalized.equals("token")
                || normalized.endsWith("token")
                || normalized.contains("email")
                || normalized.contains("password")
                || normalized.contains("reasoning")
                || normalized.contains("chainofthought")
                || normalized.contains("prompt");
    }

    private enum AuditKind {
        INTEGER,
        NON_NEGATIVE_NUMBER,
        BOOLEAN,
        SAFE_STRING,
        POSITIVE_ID_ARRAY,
        SAFE_STRING_ARRAY,
        OBJECT_ARRAY
    }

    private record AuditField(AuditKind kind, long minimum, long maximum, int maxLength,
                              int maxItems, Map<String, AuditField> nestedSchema) {

        private static AuditField integer(long minimum, long maximum) {
            return new AuditField(AuditKind.INTEGER, minimum, maximum, 0, 0, Map.of());
        }

        private static AuditField nonNegativeNumber() {
            return new AuditField(
                    AuditKind.NON_NEGATIVE_NUMBER, 0L, 0L, 0, 0, Map.of());
        }

        private static AuditField bool() {
            return new AuditField(AuditKind.BOOLEAN, 0L, 0L, 0, 0, Map.of());
        }

        private static AuditField safeString(int maxLength) {
            return new AuditField(
                    AuditKind.SAFE_STRING, 0L, 0L, maxLength, 0, Map.of());
        }

        private static AuditField positiveIdArray(int maxItems) {
            return new AuditField(
                    AuditKind.POSITIVE_ID_ARRAY, 1L, Long.MAX_VALUE, 0, maxItems, Map.of());
        }

        private static AuditField safeStringArray(int maxItems, int maxLength) {
            return new AuditField(
                    AuditKind.SAFE_STRING_ARRAY, 0L, 0L, maxLength, maxItems, Map.of());
        }

        private static AuditField objectArray(Map<String, AuditField> nestedSchema, int maxItems) {
            return new AuditField(AuditKind.OBJECT_ARRAY, 0L, 0L, 0, maxItems,
                    Map.copyOf(nestedSchema));
        }
    }
}
