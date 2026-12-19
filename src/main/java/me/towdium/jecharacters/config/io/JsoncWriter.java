package me.towdium.jecharacters.config.io;

import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Pure Java 8 deterministic pretty-printing JSON / JSONC serializer.
 */
public final class JsoncWriter {

    private JsoncWriter() {
    }

    public static String writePretty(Object value) {
        StringBuilder sb = new StringBuilder(512);
        writeValue(sb, value, 0);
        sb.append('\n');
        return sb.toString();
    }

    public static String escapeString(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2);
        appendEscapedString(sb, s);
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void writeValue(StringBuilder sb, Object value, int indent) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof Boolean) {
            sb.append(((Boolean) value).booleanValue() ? "true" : "false");
        } else if (value instanceof Number) {
            if (value instanceof Double) {
                double d = ((Double) value).doubleValue();
                if (Double.isNaN(d) || Double.isInfinite(d)) {
                    sb.append("null");
                } else {
                    sb.append(value);
                }
            } else if (value instanceof Float) {
                float f = ((Float) value).floatValue();
                if (Float.isNaN(f) || Float.isInfinite(f)) {
                    sb.append("null");
                } else {
                    sb.append(value);
                }
            } else {
                sb.append(value);
            }
        } else if (value instanceof String) {
            appendEscapedString(sb, (String) value);
        } else if (value instanceof Map) {
            writeMap(sb, (Map<String, Object>) value, indent);
        } else if (value instanceof List) {
            writeList(sb, (List<Object>) value, indent);
        } else {
            appendEscapedString(sb, String.valueOf(value));
        }
    }

    private static void writeMap(StringBuilder sb, Map<String, Object> map, int indent) {
        if (map.isEmpty()) {
            sb.append("{}");
            return;
        }
        sb.append("{\n");
        Iterator<Map.Entry<String, Object>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Object> entry = it.next();
            appendIndent(sb, indent + 1);
            appendEscapedString(sb, entry.getKey());
            sb.append(": ");
            writeValue(sb, entry.getValue(), indent + 1);
            if (it.hasNext()) {
                sb.append(',');
            }
            sb.append('\n');
        }
        appendIndent(sb, indent);
        sb.append('}');
    }

    private static void writeList(StringBuilder sb, List<Object> list, int indent) {
        if (list.isEmpty()) {
            sb.append("[]");
            return;
        }
        sb.append("[\n");
        for (int i = 0; i < list.size(); i++) {
            appendIndent(sb, indent + 1);
            writeValue(sb, list.get(i), indent + 1);
            if (i + 1 < list.size()) {
                sb.append(',');
            }
            sb.append('\n');
        }
        appendIndent(sb, indent);
        sb.append(']');
    }

    private static void appendIndent(StringBuilder sb, int level) {
        for (int i = 0; i < level; i++) {
            sb.append("  ");
        }
    }

    private static void appendEscapedString(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                    break;
            }
        }
        sb.append('"');
    }
}
