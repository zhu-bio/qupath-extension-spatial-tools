package qupath.ext.spatialtools;

/**
 * How a tag search updates the current selection (JOSM {@code SearchMode} analogue).
 */
public enum SearchMode {
    /** Replace selection. */
    REPLACE('R'),
    /** Add matches to selection. */
    ADD('A'),
    /** Remove matches from selection. */
    REMOVE('D'),
    /** Keep matches that are already selected. */
    IN_SELECTION('S');

    private final char code;

    SearchMode(char code) {
        this.code = code;
    }

    public char getCode() {
        return code;
    }

    public static SearchMode fromCode(char code) {
        for (SearchMode mode : values()) {
            if (mode.code == code) {
                return mode;
            }
        }
        return null;
    }

    public static SearchMode fromNameOrCode(String text) {
        if (text == null || text.isBlank()) {
            return REPLACE;
        }
        String trimmed = text.trim();
        if (trimmed.length() == 1) {
            SearchMode fromCode = fromCode(Character.toUpperCase(trimmed.charAt(0)));
            if (fromCode != null) {
                return fromCode;
            }
        }
        try {
            return SearchMode.valueOf(trimmed.toUpperCase());
        } catch (IllegalArgumentException e) {
            return REPLACE;
        }
    }
}
