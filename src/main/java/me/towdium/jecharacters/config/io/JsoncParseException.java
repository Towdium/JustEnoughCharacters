package me.towdium.jecharacters.config.io;

/**
 * Thrown when {@link JsoncParser} encounters malformed JSON / JSONC input.
 */
public final class JsoncParseException extends RuntimeException {

    private final int line;
    private final int column;

    public JsoncParseException(String message, int line, int column) {
        super(message + " (at line " + line + ", column " + column + ")");
        this.line = line;
        this.column = column;
    }

    public int line() {
        return line;
    }

    public int column() {
        return column;
    }
}
