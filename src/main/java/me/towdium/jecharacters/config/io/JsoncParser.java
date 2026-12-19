package me.towdium.jecharacters.config.io;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Zero-dependency pure Java 8 JSON / JSONC / JSON5-subset recursive-descent parser.
 * <p>Supports:
 * <ul>
 *   <li>Standard RFC 8259 JSON values ({@link LinkedHashMap}, {@link ArrayList}, {@link String}, {@link Long}/{@link Double}, {@link Boolean}, {@code null})</li>
 *   <li>Single-line ({@code //}) and block ({@code /* ... *&#47;}) comments</li>
 *   <li>Trailing commas in objects and arrays</li>
 *   <li>Single-quoted strings and unquoted identifier object keys</li>
 *   <li>Leading UTF-8 BOM ({@code \uFEFF})</li>
 * </ul>
 */
public final class JsoncParser {

    private static final int MAX_DEPTH = 128;

    private final String input;
    private final int len;
    private int pos;
    private int line = 1;
    private int col = 1;

    private JsoncParser(String input) {
        if (input == null) {
            this.input = "";
        } else if (!input.isEmpty() && input.charAt(0) == '\uFEFF') {
            this.input = input.substring(1);
        } else {
            this.input = input;
        }
        this.len = this.input.length();
    }

    public static Object parse(String text) {
        JsoncParser parser = new JsoncParser(text);
        parser.skipWhitespaceAndComments();
        if (parser.isEof()) {
            throw parser.error("Empty JSON document");
        }
        Object value = parser.parseValue(0);
        parser.skipWhitespaceAndComments();
        if (!parser.isEof()) {
            throw parser.error("Unexpected trailing character '" + parser.peek() + "'");
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object value = parse(text);
        if (!(value instanceof Map)) {
            throw new JsoncParseException("Expected top-level JSON object", 1, 1);
        }
        return (Map<String, Object>) value;
    }

    private Object parseValue(int depth) {
        if (depth > MAX_DEPTH) {
            throw error("Maximum JSON nesting depth exceeded");
        }
        skipWhitespaceAndComments();
        if (isEof()) {
            throw error("Unexpected end of input");
        }
        char c = peek();
        if (c == '{') {
            return parseObjectInternal(depth + 1);
        }
        if (c == '[') {
            return parseArray(depth + 1);
        }
        if (c == '"' || c == '\'') {
            return parseString(c);
        }
        if (c == 't') {
            expectKeyword("true");
            return Boolean.TRUE;
        }
        if (c == 'f') {
            expectKeyword("false");
            return Boolean.FALSE;
        }
        if (c == 'n') {
            expectKeyword("null");
            return null;
        }
        if (c == '-' || c == '+' || (c >= '0' && c <= '9') || c == '.') {
            return parseNumber();
        }
        throw error("Unexpected token starting with '" + c + "'");
    }

    private Map<String, Object> parseObjectInternal(int depth) {
        next(); // consume '{'
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        skipWhitespaceAndComments();
        if (!isEof() && peek() == '}') {
            next();
            return map;
        }
        while (true) {
            skipWhitespaceAndComments();
            if (isEof()) {
                throw error("Unterminated object");
            }
            if (peek() == '}') {
                next();
                return map;
            }
            String key;
            char c = peek();
            if (c == '"' || c == '\'') {
                key = parseString(c);
            } else if (isIdentStart(c)) {
                key = parseUnquotedKey();
            } else {
                throw error("Expected object key, found '" + c + "'");
            }
            skipWhitespaceAndComments();
            if (isEof() || peek() != ':') {
                throw error("Expected ':' after key \"" + key + "\"");
            }
            next(); // consume ':'
            Object value = parseValue(depth);
            map.put(key, value);
            skipWhitespaceAndComments();
            if (isEof()) {
                throw error("Unterminated object after key \"" + key + "\"");
            }
            char sep = peek();
            if (sep == ',') {
                next();
                skipWhitespaceAndComments();
                if (!isEof() && peek() == '}') {
                    next();
                    return map;
                }
            } else if (sep == '}') {
                next();
                return map;
            } else {
                throw error("Expected ',' or '}' in object, found '" + sep + "'");
            }
        }
    }

    private List<Object> parseArray(int depth) {
        next(); // consume '['
        List<Object> list = new ArrayList<Object>();
        skipWhitespaceAndComments();
        if (!isEof() && peek() == ']') {
            next();
            return list;
        }
        while (true) {
            skipWhitespaceAndComments();
            if (isEof()) {
                throw error("Unterminated array");
            }
            if (peek() == ']') {
                next();
                return list;
            }
            list.add(parseValue(depth));
            skipWhitespaceAndComments();
            if (isEof()) {
                throw error("Unterminated array");
            }
            char sep = peek();
            if (sep == ',') {
                next();
                skipWhitespaceAndComments();
                if (!isEof() && peek() == ']') {
                    next();
                    return list;
                }
            } else if (sep == ']') {
                next();
                return list;
            } else {
                throw error("Expected ',' or ']' in array, found '" + sep + "'");
            }
        }
    }

    private String parseString(char quote) {
        int startLine = line;
        int startCol = col;
        next(); // consume opening quote
        StringBuilder sb = new StringBuilder();
        while (!isEof()) {
            char c = next();
            if (c == quote) {
                return sb.toString();
            }
            if (c == '\\') {
                if (isEof()) {
                    throw new JsoncParseException("Unterminated escape sequence", line, col);
                }
                char esc = next();
                switch (esc) {
                    case '"': sb.append('"'); break;
                    case '\'': sb.append('\''); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (pos + 4 > len) {
                            throw error("Incomplete unicode escape");
                        }
                        int code = 0;
                        for (int i = 0; i < 4; i++) {
                            char hex = next();
                            int digit = Character.digit(hex, 16);
                            if (digit < 0) {
                                throw error("Invalid hex digit '" + hex + "' in unicode escape");
                            }
                            code = (code << 4) | digit;
                        }
                        sb.append((char) code);
                        break;
                    case '\n':
                        // JSON5 line continuation
                        break;
                    case '\r':
                        if (!isEof() && peek() == '\n') {
                            next();
                        }
                        break;
                    default:
                        throw error("Invalid escape character '\\" + esc + "'");
                }
            } else if (c == '\n' || c == '\r') {
                throw new JsoncParseException("Unterminated string literal", startLine, startCol);
            } else {
                sb.append(c);
            }
        }
        throw new JsoncParseException("Unterminated string literal", startLine, startCol);
    }

    private String parseUnquotedKey() {
        StringBuilder sb = new StringBuilder();
        while (!isEof() && isIdentPart(peek())) {
            sb.append(next());
        }
        return sb.toString();
    }

    private Number parseNumber() {
        int startPos = pos;
        int startLine = line;
        int startCol = col;
        boolean isFloat = false;
        if (!isEof() && (peek() == '-' || peek() == '+')) {
            next();
        }
        while (!isEof() && peek() >= '0' && peek() <= '9') {
            next();
        }
        if (!isEof() && peek() == '.') {
            isFloat = true;
            next();
            while (!isEof() && peek() >= '0' && peek() <= '9') {
                next();
            }
        }
        if (!isEof() && (peek() == 'e' || peek() == 'E')) {
            isFloat = true;
            next();
            if (!isEof() && (peek() == '+' || peek() == '-')) {
                next();
            }
            while (!isEof() && peek() >= '0' && peek() <= '9') {
                next();
            }
        }
        String raw = input.substring(startPos, pos);
        try {
            if (isFloat) {
                return Double.valueOf(Double.parseDouble(raw));
            }
            return Long.valueOf(Long.parseLong(raw));
        } catch (NumberFormatException e) {
            try {
                return Double.valueOf(Double.parseDouble(raw));
            } catch (NumberFormatException e2) {
                throw new JsoncParseException("Invalid number literal '" + raw + "'", startLine, startCol);
            }
        }
    }

    private void expectKeyword(String keyword) {
        int startLine = line;
        int startCol = col;
        for (int i = 0; i < keyword.length(); i++) {
            if (isEof() || next() != keyword.charAt(i)) {
                throw new JsoncParseException("Expected '" + keyword + "'", startLine, startCol);
            }
        }
        if (!isEof() && isIdentPart(peek())) {
            throw new JsoncParseException("Unexpected identifier after '" + keyword + "'", startLine, startCol);
        }
    }

    private void skipWhitespaceAndComments() {
        while (!isEof()) {
            char c = peek();
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                next();
            } else if (c == '/' && pos + 1 < len) {
                char second = input.charAt(pos + 1);
                if (second == '/') {
                    next();
                    next();
                    while (!isEof() && peek() != '\n') {
                        next();
                    }
                } else if (second == '*') {
                    int startLine = line;
                    int startCol = col;
                    next();
                    next();
                    boolean closed = false;
                    while (!isEof()) {
                        char ch = next();
                        if (ch == '*' && !isEof() && peek() == '/') {
                            next();
                            closed = true;
                            break;
                        }
                    }
                    if (!closed) {
                        throw new JsoncParseException("Unterminated block comment", startLine, startCol);
                    }
                } else {
                    break;
                }
            } else {
                break;
            }
        }
    }

    private static boolean isIdentStart(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_' || c == '$';
    }

    private static boolean isIdentPart(char c) {
        return isIdentStart(c) || (c >= '0' && c <= '9') || c == '-';
    }

    private boolean isEof() {
        return pos >= len;
    }

    private char peek() {
        return input.charAt(pos);
    }

    private char next() {
        char c = input.charAt(pos++);
        if (c == '\n') {
            line++;
            col = 1;
        } else {
            col++;
        }
        return c;
    }

    private JsoncParseException error(String message) {
        return new JsoncParseException(message, line, col);
    }
}
