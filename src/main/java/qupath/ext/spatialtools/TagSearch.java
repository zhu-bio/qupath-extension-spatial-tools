package qupath.ext.spatialtools;

import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Tag search v1: {@code key=value} and {@code key=} (empty). Keys must be active tags.
 */
public final class TagSearch {

    public record Query(String key, String value) {
    }

    private TagSearch() {
    }

    public static Query parse(String expression) {
        if (expression == null || expression.isBlank()) {
            throw new IllegalArgumentException("Enter a search expression of the form key=value.");
        }
        String trimmed = expression.trim();
        int eq = trimmed.indexOf('=');
        if (eq < 0) {
            throw new IllegalArgumentException("Expression must be key=value or key= (empty value).");
        }
        String key = trimmed.substring(0, eq).trim();
        String value = trimmed.substring(eq + 1);
        if (key.isEmpty()) {
            throw new IllegalArgumentException("Search key must not be empty.");
        }
        return new Query(key, value);
    }

    /**
     * Resolve {@code requested} against active keys (exact, then case-insensitive).
     *
     * @throws IllegalArgumentException if the key is unknown or not active
     */
    public static String requireActiveKey(String requested, Collection<String> activeKeys,
                                          Collection<String> attributeKeys) {
        String active = findKey(requested, activeKeys);
        if (active != null) {
            return active;
        }
        String attribute = findKey(requested, attributeKeys);
        if (attribute != null) {
            throw new IllegalArgumentException(
                    "Key '" + requested + "' is not an active tag. Use Reselect tag columns… to activate it.");
        }
        throw new IllegalArgumentException("Unknown tag key '" + requested + "'.");
    }

    public static BitSet match(List<SpatialPoint> points, String key, String value) {
        BitSet bits = new BitSet();
        String expected = value == null ? "" : value;
        for (int i = 0; i < points.size(); i++) {
            if (expected.equals(points.get(i).getAttribute(key))) {
                bits.set(i);
            }
        }
        return bits;
    }

    private static String findKey(String requested, Collection<String> keys) {
        if (requested == null || keys == null) {
            return null;
        }
        for (String key : keys) {
            if (requested.equals(key)) {
                return key;
            }
        }
        for (String key : keys) {
            if (key != null && requested.equalsIgnoreCase(key)) {
                return key;
            }
        }
        return null;
    }

    static boolean equalsIgnoreCaseCommitted(String key) {
        return key != null && "committed".equals(key.trim().toLowerCase(Locale.ROOT));
    }
}
