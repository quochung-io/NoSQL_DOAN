package com.nosql.routing.util;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;

/**
 * Tiện ích chuyển đổi JsonNode từ Dgraph sang Map/List Java an toàn cho Thymeleaf.
 */
public final class JsonHelper {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonHelper() {
    }

    public static List<Map<String, Object>> toMapList(JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return new ArrayList<>();
        }
        return MAPPER.convertValue(arrayNode, new TypeReference<List<Map<String, Object>>>() {});
    }

    public static Map<String, Object> toMap(JsonNode objNode) {
        if (objNode == null || objNode.isNull() || objNode.isMissingNode()) {
            return null;
        }
        return MAPPER.convertValue(objNode, new TypeReference<Map<String, Object>>() {});
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> firstMap(Object raw) {
        if (raw instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        if (raw instanceof List<?> list && !list.isEmpty()) {
            Object first = list.get(0);
            if (first instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> asMapList(Object raw) {
        if (raw instanceof List<?> list) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    result.add((Map<String, Object>) map);
                }
            }
            return result;
        }
        if (raw instanceof Map<?, ?> map) {
            List<Map<String, Object>> result = new ArrayList<>();
            result.add((Map<String, Object>) map);
            return result;
        }
        return Collections.emptyList();
    }

    public static String str(Map<String, Object> map, String key, String defaultVal) {
        if (map == null) return defaultVal;
        Object v = map.get(key);
        return v != null ? String.valueOf(v) : defaultVal;
    }

    public static boolean boolVal(Map<String, Object> map, String key, boolean defaultVal) {
        if (map == null) return defaultVal;
        Object v = map.get(key);
        if (v instanceof Boolean b) return b;
        if (v != null) return Boolean.parseBoolean(String.valueOf(v));
        return defaultVal;
    }
}
