package qupath.ext.spatialtools.io;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Discover and resolve CSV coordinate column pairs: bare {@code x}/{@code y} plus
 * matching {@code x_<suffix>}/{@code y_<suffix>} attribute columns.
 */
public final class CoordPairColumns {

    private static final Pattern SUFFIX_PATTERN = Pattern.compile("[A-Za-z0-9_]+");

    private CoordPairColumns() {
    }

    /**
     * @param suffix empty string for bare {@code x}/{@code y}; otherwise the part after {@code x_}/{@code y_}
     * @param xName  original header spelling for the x column ({@code "x"} when bare)
     * @param yName  original header spelling for the y column ({@code "y"} when bare)
     */
    public record CoordPair(String suffix, String xName, String yName) {
        public CoordPair {
            suffix = suffix == null ? "" : suffix;
            xName = xName == null ? "x" : xName;
            yName = yName == null ? "y" : yName;
        }

        public boolean isBare() {
            return suffix.isEmpty();
        }

        /** Status-bar / short label: {@code (bare)} or the suffix only. */
        public String label() {
            return isBare() ? "(bare)" : suffix;
        }

        /** Dialog label, e.g. {@code x / y} or {@code x_he / y_he}. */
        public String displayName() {
            return xName + " / " + yName;
        }
    }

    /**
     * Bare pair first, then each matching {@code x_S}/{@code y_S} in attribute order
     * (first-seen {@code x_*} column wins for spelling).
     */
    public static List<CoordPair> discoverPairs(Collection<String> attributeKeys) {
        List<CoordPair> pairs = new ArrayList<>();
        pairs.add(new CoordPair("", "x", "y"));
        if (attributeKeys == null || attributeKeys.isEmpty()) {
            return List.copyOf(pairs);
        }

        Map<String, String> xBySuffix = new LinkedHashMap<>();
        Map<String, String> yBySuffix = new LinkedHashMap<>();
        for (String header : attributeKeys) {
            if (header == null) {
                continue;
            }
            String trimmed = header.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String lower = trimmed.toLowerCase(Locale.ROOT);
            if (lower.startsWith("x_") && lower.length() > 2) {
                String suffixKey = lower.substring(2);
                xBySuffix.putIfAbsent(suffixKey, trimmed);
            } else if (lower.startsWith("y_") && lower.length() > 2) {
                String suffixKey = lower.substring(2);
                yBySuffix.putIfAbsent(suffixKey, trimmed);
            }
        }
        for (Map.Entry<String, String> entry : xBySuffix.entrySet()) {
            String yName = yBySuffix.get(entry.getKey());
            if (yName == null) {
                continue;
            }
            String xName = entry.getValue();
            String suffix = stripPrefix(xName, 2);
            pairs.add(new CoordPair(suffix, xName, yName));
        }
        return List.copyOf(pairs);
    }

    /** Non-bare pairs only ({@code x_S}/{@code y_S}), in discovery order. */
    public static List<CoordPair> suffixPairs(Collection<String> attributeKeys) {
        return suffixPairs(discoverPairs(attributeKeys));
    }

    /** Non-bare pairs only, preserving order from {@code pairs}. */
    public static List<CoordPair> suffixPairs(List<CoordPair> pairs) {
        if (pairs == null || pairs.isEmpty()) {
            return List.of();
        }
        List<CoordPair> suffixes = new ArrayList<>();
        for (CoordPair pair : pairs) {
            if (pair != null && !pair.isBare()) {
                suffixes.add(pair);
            }
        }
        return List.copyOf(suffixes);
    }

    public static Optional<CoordPair> resolve(String suffix, List<CoordPair> pairs) {
        String want = suffix == null ? "" : suffix;
        if (pairs == null) {
            return Optional.empty();
        }
        for (CoordPair pair : pairs) {
            if (pair.suffix().equalsIgnoreCase(want)) {
                return Optional.of(pair);
            }
        }
        return Optional.empty();
    }

    /** True when both {@code x_<suffix>} and {@code y_<suffix>} already exist among attributes. */
    public static boolean hasPair(String suffix, Collection<String> attributeKeys) {
        if (suffix == null || suffix.isEmpty() || attributeKeys == null) {
            return false;
        }
        String xWant = "x_" + suffix;
        String yWant = "y_" + suffix;
        boolean hasX = false;
        boolean hasY = false;
        for (String key : attributeKeys) {
            if (key == null) {
                continue;
            }
            String lower = key.trim().toLowerCase(Locale.ROOT);
            if (lower.equals(xWant.toLowerCase(Locale.ROOT))) {
                hasX = true;
            } else if (lower.equals(yWant.toLowerCase(Locale.ROOT))) {
                hasY = true;
            }
        }
        return hasX && hasY;
    }

    public static boolean isCoordPairColumn(String header, List<CoordPair> pairs) {
        if (header == null || pairs == null) {
            return false;
        }
        for (CoordPair pair : pairs) {
            if (pair.isBare()) {
                continue;
            }
            if (pair.xName().equals(header) || pair.yName().equals(header)) {
                return true;
            }
        }
        return false;
    }

    /** Attribute keys that may be used as tags (excludes discovered pair columns). */
    public static List<String> taggableKeys(Collection<String> attributeKeys) {
        List<CoordPair> pairs = discoverPairs(attributeKeys);
        List<String> taggable = new ArrayList<>();
        if (attributeKeys == null) {
            return taggable;
        }
        for (String key : attributeKeys) {
            if (!isCoordPairColumn(key, pairs)) {
                taggable.add(key);
            }
        }
        return taggable;
    }

    public static boolean isCoordPairColumnName(String header) {
        if (header == null) {
            return false;
        }
        String lower = header.trim().toLowerCase(Locale.ROOT);
        return (lower.startsWith("x_") || lower.startsWith("y_")) && lower.length() > 2;
    }

    public static String validateSuffix(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Suffix must not be blank.");
        }
        String suffix = raw.trim();
        if (!SUFFIX_PATTERN.matcher(suffix).matches()) {
            throw new IllegalArgumentException(
                    "Suffix must match [A-Za-z0-9_]+ (got '" + suffix + "').");
        }
        return suffix;
    }

    public static String columnX(String suffix) {
        return "x_" + validateSuffix(suffix);
    }

    public static String columnY(String suffix) {
        return "y_" + validateSuffix(suffix);
    }

    public static double parseNumeric(String value, String column, int pointIndex) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Missing numeric " + column + " at point " + pointIndex);
        }
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "Invalid " + column + " at point " + pointIndex + ": " + value, e);
        }
    }

    public static String formatCoord(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "";
        }
        if (value == (long) value) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    /** Case-insensitive membership for a header among attribute keys. */
    public static String findExistingSpelling(Collection<String> attributeKeys, String want) {
        if (attributeKeys == null || want == null) {
            return want;
        }
        String lower = want.toLowerCase(Locale.ROOT);
        for (String key : attributeKeys) {
            if (key != null && key.trim().toLowerCase(Locale.ROOT).equals(lower)) {
                return key;
            }
        }
        return want;
    }

    private static String stripPrefix(String header, int prefixLen) {
        if (header.length() <= prefixLen) {
            return "";
        }
        return header.substring(prefixLen);
    }
}
