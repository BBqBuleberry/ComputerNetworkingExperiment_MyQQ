package myqq.common;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A very small, dependency-free JSON reader/writer used by both MyQQ versions.
 *
 * <p>Only standard JSON is accepted. Objects become {@link LinkedHashMap},
 * arrays become {@link ArrayList}, integral numbers become {@link Long} and
 * decimal/exponent numbers become {@link BigDecimal}. The implementation is
 * intentionally limited to data transfer (no reflection-based bean binding).</p>
 */
public final class Json {
    private static final int MAX_DEPTH = 40;

    private Json() {
    }

    public static String stringify(Object value) {
        StringBuilder out = new StringBuilder(256);
        writeValue(value, out, 0);
        return out.toString();
    }

    public static Object parse(String text) {
        if (text == null) {
            throw new JsonException("JSON 文本不能为空");
        }
        Parser parser = new Parser(text);
        Object value = parser.readValue(0);
        parser.skipWhitespace();
        if (!parser.atEnd()) {
            throw parser.error("JSON 末尾存在多余内容");
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object value = parse(text);
        if (!(value instanceof Map)) {
            throw new JsonException("JSON 顶层必须是对象");
        }
        return (Map<String, Object>) value;
    }

    private static void writeValue(Object value, StringBuilder out, int depth) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("JSON 嵌套层数过深");
        }
        if (value == null) {
            out.append("null");
        } else if (value instanceof String) {
            writeString((String) value, out);
        } else if (value instanceof Boolean) {
            out.append(value.toString());
        } else if (value instanceof Number) {
            writeNumber((Number) value, out);
        } else if (value instanceof Map) {
            writeObject((Map<?, ?>) value, out, depth);
        } else if (value instanceof Iterable) {
            writeArray((Iterable<?>) value, out, depth);
        } else if (value.getClass().isArray()) {
            out.append('[');
            int length = Array.getLength(value);
            for (int i = 0; i < length; i++) {
                if (i > 0) {
                    out.append(',');
                }
                writeValue(Array.get(value, i), out, depth + 1);
            }
            out.append(']');
        } else {
            throw new IllegalArgumentException("无法写入 JSON 的类型: " + value.getClass().getName());
        }
    }

    private static void writeNumber(Number n, StringBuilder out) {
        if (n instanceof Double || n instanceof Float) {
            double d = n.doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                throw new IllegalArgumentException("JSON 不允许 NaN 或 Infinity");
            }
        }
        if (n instanceof BigDecimal) {
            out.append(((BigDecimal) n).toPlainString());
        } else {
            out.append(n.toString());
        }
    }

    private static void writeObject(Map<?, ?> map, StringBuilder out, int depth) {
        out.append('{');
        boolean first = true;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() == null) {
                throw new IllegalArgumentException("JSON 对象的键不能为 null");
            }
            if (!first) {
                out.append(',');
            }
            first = false;
            writeString(String.valueOf(entry.getKey()), out);
            out.append(':');
            writeValue(entry.getValue(), out, depth + 1);
        }
        out.append('}');
    }

    private static void writeArray(Iterable<?> values, StringBuilder out, int depth) {
        out.append('[');
        boolean first = true;
        for (Object value : values) {
            if (!first) {
                out.append(',');
            }
            first = false;
            writeValue(value, out, depth + 1);
        }
        out.append(']');
    }

    private static void writeString(String value, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\b':
                    out.append("\\b");
                    break;
                case '\f':
                    out.append("\\f");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        out.append('"');
    }

    public static final class JsonException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public JsonException(String message) {
            super(message);
        }
    }

    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text;
        }

        boolean atEnd() {
            return pos >= text.length();
        }

        void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        Object readValue(int depth) {
            if (depth > MAX_DEPTH) {
                throw error("JSON 嵌套层数过深");
            }
            skipWhitespace();
            if (atEnd()) {
                throw error("JSON 意外结束");
            }
            char c = text.charAt(pos);
            switch (c) {
                case '{':
                    return readObject(depth + 1);
                case '[':
                    return readArray(depth + 1);
                case '"':
                    return readString();
                case 't':
                    expectLiteral("true");
                    return Boolean.TRUE;
                case 'f':
                    expectLiteral("false");
                    return Boolean.FALSE;
                case 'n':
                    expectLiteral("null");
                    return null;
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) {
                        return readNumber();
                    }
                    throw error("无法识别的 JSON 值");
            }
        }

        private Map<String, Object> readObject(int depth) {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            pos++; // {
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                if (!peek('"')) {
                    throw error("JSON 对象的键必须是字符串");
                }
                String key = readString();
                skipWhitespace();
                if (!peek(':')) {
                    throw error("JSON 对象的键后缺少冒号");
                }
                pos++;
                Object value = readValue(depth);
                map.put(key, value);
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                    continue;
                }
                if (peek('}')) {
                    pos++;
                    return map;
                }
                throw error("JSON 对象缺少逗号或右花括号");
            }
        }

        private List<Object> readArray(int depth) {
            List<Object> list = new ArrayList<Object>();
            pos++; // [
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (true) {
                list.add(readValue(depth));
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                    continue;
                }
                if (peek(']')) {
                    pos++;
                    return list;
                }
                throw error("JSON 数组缺少逗号或右方括号");
            }
        }

        private String readString() {
            pos++; // opening quote
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') {
                    return out.toString();
                }
                if (c == '\\') {
                    if (pos >= text.length()) {
                        throw error("JSON 转义序列不完整");
                    }
                    char esc = text.charAt(pos++);
                    switch (esc) {
                        case '"':
                            out.append('"');
                            break;
                        case '\\':
                            out.append('\\');
                            break;
                        case '/':
                            out.append('/');
                            break;
                        case 'b':
                            out.append('\b');
                            break;
                        case 'f':
                            out.append('\f');
                            break;
                        case 'n':
                            out.append('\n');
                            break;
                        case 'r':
                            out.append('\r');
                            break;
                        case 't':
                            out.append('\t');
                            break;
                        case 'u':
                            if (pos + 4 > text.length()) {
                                throw error("JSON Unicode 转义不完整");
                            }
                            String hex = text.substring(pos, pos + 4);
                            try {
                                out.append((char) Integer.parseInt(hex, 16));
                            } catch (NumberFormatException e) {
                                throw error("JSON Unicode 转义无效");
                            }
                            pos += 4;
                            break;
                        default:
                            throw error("JSON 不支持的转义字符");
                    }
                } else if (c < 0x20) {
                    throw error("JSON 字符串中出现未转义的控制字符");
                } else {
                    out.append(c);
                }
            }
            throw error("JSON 字符串没有结束引号");
        }

        private Number readNumber() {
            int start = pos;
            if (peek('-')) {
                pos++;
            }
            if (pos >= text.length()) {
                throw error("JSON 数字不完整");
            }
            if (peek('0')) {
                pos++;
                if (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                    throw error("JSON 数字不能有前导零");
                }
            } else if (pos < text.length() && text.charAt(pos) >= '1' && text.charAt(pos) <= '9') {
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                    pos++;
                }
            } else {
                throw error("JSON 数字格式错误");
            }
            boolean decimal = false;
            if (pos < text.length() && text.charAt(pos) == '.') {
                decimal = true;
                pos++;
                int fractionStart = pos;
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                    pos++;
                }
                if (pos == fractionStart) {
                    throw error("JSON 小数部分缺失");
                }
            }
            if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                decimal = true;
                pos++;
                if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) {
                    pos++;
                }
                int exponentStart = pos;
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                    pos++;
                }
                if (pos == exponentStart) {
                    throw error("JSON 指数部分缺失");
                }
            }
            String token = text.substring(start, pos);
            try {
                if (!decimal) {
                    return Long.valueOf(token);
                }
                return new BigDecimal(token);
            } catch (NumberFormatException e) {
                throw error("JSON 数字超出范围");
            }
        }

        private void expectLiteral(String literal) {
            if (!text.startsWith(literal, pos)) {
                throw error("JSON 字面量错误");
            }
            pos += literal.length();
        }

        private boolean peek(char expected) {
            return pos < text.length() && text.charAt(pos) == expected;
        }

        JsonException error(String message) {
            return new JsonException(message + "（位置 " + pos + "）");
        }
    }
}
