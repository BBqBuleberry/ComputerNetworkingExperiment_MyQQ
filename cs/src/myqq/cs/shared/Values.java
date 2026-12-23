package myqq.cs.shared;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Safe converters for maps produced by the small JSON parser. */
public final class Values {
    private Values() {
    }

    public static String string(Map<String, Object> map, String key, String defaultValue) {
        if (map == null) {
            return defaultValue;
        }
        Object value = map.get(key);
        if (value == null) {
            return defaultValue;
        }
        return String.valueOf(value);
    }

    public static long longValue(Map<String, Object> map, String key, long defaultValue) {
        if (map == null) {
            return defaultValue;
        }
        Object value = map.get(key);
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            try {
                return Long.parseLong(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    public static int intValue(Map<String, Object> map, String key, int defaultValue) {
        long value = longValue(map, key, defaultValue);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            return defaultValue;
        }
        return (int) value;
    }

    /** Returns null for missing, JSON null and empty string. */
    public static Integer nullableInt(Map<String, Object> map, String key) {
        if (map == null) {
            return null;
        }
        Object value = map.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            long number = ((Number) value).longValue();
            if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
                return null;
            }
            return (int) number;
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            if (text.length() == 0) {
                return null;
            }
            try {
                return Integer.valueOf(text);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public static boolean booleanValue(Map<String, Object> map, String key, boolean defaultValue) {
        if (map == null) {
            return defaultValue;
        }
        Object value = map.get(key);
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof String) {
            return Boolean.parseBoolean((String) value);
        }
        return defaultValue;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object value) {
        if (value instanceof Map) {
            return (Map<String, Object>) value;
        }
        return Collections.emptyMap();
    }

    public static List<Object> list(Object value) {
        if (value instanceof List) {
            @SuppressWarnings("unchecked")
            List<Object> list = (List<Object>) value;
            return list;
        }
        return Collections.emptyList();
    }

    public static List<Map<String, Object>> mapList(Object value) {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        for (Object item : list(value)) {
            if (item instanceof Map) {
                result.add(map(item));
            }
        }
        return result;
    }
}
