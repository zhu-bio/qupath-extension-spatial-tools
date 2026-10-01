package qupath.ext.spatialtools;

import qupath.ext.spatialtools.io.CoordPairColumns;
import qupath.lib.color.ColorToolsAwt;

import java.awt.Color;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * Persist Spatial Tools UI prefs. Node {@code qupath/ext/spatialtools} (no {@code align} child).
 */
public final class PointDisplayPrefs {

    public static final String PREFS_NODE = "qupath/ext/spatialtools";
    private static final String LEGACY_ALIGN_NODE = "qupath/ext/spatialtools/align";
    private static final String KEY_SEP = "\n";

    private static final String KEY_R = "pointColorR";
    private static final String KEY_G = "pointColorG";
    private static final String KEY_B = "pointColorB";
    private static final String KEY_A = "pointColorA";
    private static final String KEY_SEL_R = "selectedColorR";
    private static final String KEY_SEL_G = "selectedColorG";
    private static final String KEY_SEL_B = "selectedColorB";
    private static final String KEY_SEL_A = "selectedColorA";
    private static final String KEY_SIZE = "pointSizeScale";
    private static final String KEY_DOWNSAMPLE = "downsampleScale";
    private static final String KEY_DISPLAY_DOWNSAMPLE = "displayDownsampling";
    private static final String KEY_LAST_DIR = "lastChooserDirectory";
    private static final String KEY_LAST_CSV_DIR = "lastCsvChooserDirectory";
    private static final String KEY_LAST_OBJECT_DIR = "lastObjectImportDirectory";
    private static final String KEY_LAST_SOURCE_NM = "lastSourcePixelSizeNm";
    private static final String KEY_LAST_CSV = "lastCsvPath";
    private static final String KEY_LAST_SEARCH = "lastSearchExpression";
    private static final String KEY_LAST_SEARCH_MODE = "lastSearchMode";
    private static final String KEY_TRANSLATE_STEP = "translateStep";
    private static final String KEY_ROTATE_STEP = "rotateStep";

    private static final int DEFAULT_R = 255;
    private static final int DEFAULT_G = 140;
    private static final int DEFAULT_B = 0;
    private static final int DEFAULT_A = 220;
    private static final int DEFAULT_SEL_R = 255;
    private static final int DEFAULT_SEL_G = 255;
    private static final int DEFAULT_SEL_B = 0;
    private static final int DEFAULT_SEL_A = 240;
    private static final double DEFAULT_SIZE = 1.0;
    private static final double DEFAULT_DOWNSAMPLE = 1.0;
    private static final boolean DEFAULT_DISPLAY_DOWNSAMPLE = true;
    public static final double DEFAULT_TRANSLATE_STEP = 1.0;
    public static final double DEFAULT_ROTATE_STEP = 0.1;

    private static Preferences prefs = Preferences.userRoot().node(PREFS_NODE);
    private static boolean migrated = false;

    private PointDisplayPrefs() {
    }

    /** Test hook: isolate prefs. Pass {@code null} to restore the real node. */
    public static void setPrefsForTesting(Preferences override) {
        if (override == null) {
            prefs = Preferences.userRoot().node(PREFS_NODE);
            migrated = false;
        } else {
            prefs = override;
            migrated = true;
        }
    }

    private static Preferences prefs() {
        migrateLegacyAlignNode();
        return prefs;
    }

    private static void migrateLegacyAlignNode() {
        if (migrated) {
            return;
        }
        migrated = true;
        try {
            if (!Preferences.userRoot().nodeExists(LEGACY_ALIGN_NODE)) {
                return;
            }
            Preferences legacy = Preferences.userRoot().node(LEGACY_ALIGN_NODE);
            if (legacy.keys().length == 0) {
                return;
            }
            copyInt(legacy, KEY_R);
            copyInt(legacy, KEY_G);
            copyInt(legacy, KEY_B);
            copyInt(legacy, KEY_A);
            copyDouble(legacy, KEY_SIZE);
            copyDouble(legacy, KEY_DOWNSAMPLE);
            if (legacy.get(KEY_DISPLAY_DOWNSAMPLE, null) != null
                    && prefs.get(KEY_DISPLAY_DOWNSAMPLE, null) == null) {
                prefs.putBoolean(KEY_DISPLAY_DOWNSAMPLE, legacy.getBoolean(KEY_DISPLAY_DOWNSAMPLE, true));
            }
            copyString(legacy, KEY_LAST_DIR);
            copyDouble(legacy, KEY_LAST_SOURCE_NM);
            flush();
            legacy.removeNode();
        } catch (BackingStoreException ignored) {
            // best-effort flatten
        }
    }

    private static void copyInt(Preferences legacy, String key) {
        if (legacy.get(key, null) != null && prefs.get(key, null) == null) {
            prefs.putInt(key, legacy.getInt(key, 0));
        }
    }

    private static void copyDouble(Preferences legacy, String key) {
        if (legacy.get(key, null) != null && prefs.get(key, null) == null) {
            prefs.putDouble(key, legacy.getDouble(key, Double.NaN));
        }
    }

    private static void copyString(Preferences legacy, String key) {
        String value = legacy.get(key, null);
        if (value != null && prefs.get(key, null) == null) {
            prefs.put(key, value);
        }
    }

    public static Color loadPointColor() {
        return loadColor(KEY_R, KEY_G, KEY_B, KEY_A, DEFAULT_R, DEFAULT_G, DEFAULT_B, DEFAULT_A);
    }

    public static Color loadSelectedColor() {
        return loadColor(KEY_SEL_R, KEY_SEL_G, KEY_SEL_B, KEY_SEL_A,
                DEFAULT_SEL_R, DEFAULT_SEL_G, DEFAULT_SEL_B, DEFAULT_SEL_A);
    }

    private static Color loadColor(String keyR, String keyG, String keyB, String keyA,
                                   int defaultR, int defaultG, int defaultB, int defaultA) {
        Preferences p = prefs();
        int r = p.getInt(keyR, defaultR);
        int g = p.getInt(keyG, defaultG);
        int b = p.getInt(keyB, defaultB);
        int a = p.getInt(keyA, defaultA);
        return ColorToolsAwt.getCachedColor(
                clampByte(r), clampByte(g), clampByte(b), clampByte(a));
    }

    public static double loadPointSizeScale() {
        double size = prefs().getDouble(KEY_SIZE, DEFAULT_SIZE);
        if (!Double.isFinite(size) || size <= 0) {
            return DEFAULT_SIZE;
        }
        return Math.max(0.25, Math.min(8.0, size));
    }

    public static double loadDownsampleScale() {
        double scale = prefs().getDouble(KEY_DOWNSAMPLE, DEFAULT_DOWNSAMPLE);
        if (!Double.isFinite(scale) || scale <= 0) {
            return DEFAULT_DOWNSAMPLE;
        }
        return clampDownsample(scale);
    }

    public static boolean loadDisplayDownsampling() {
        return prefs().getBoolean(KEY_DISPLAY_DOWNSAMPLE, DEFAULT_DISPLAY_DOWNSAMPLE);
    }

    public static void save(Color pointColor, Color selectedColor,
                            double sizeScale, double downsampleScale, boolean displayDownsampling) {
        Preferences p = prefs();
        saveColor(p, KEY_R, KEY_G, KEY_B, KEY_A, pointColor);
        saveColor(p, KEY_SEL_R, KEY_SEL_G, KEY_SEL_B, KEY_SEL_A, selectedColor);
        if (Double.isFinite(sizeScale) && sizeScale > 0) {
            p.putDouble(KEY_SIZE, Math.max(0.25, Math.min(8.0, sizeScale)));
        }
        if (Double.isFinite(downsampleScale) && downsampleScale > 0) {
            p.putDouble(KEY_DOWNSAMPLE, clampDownsample(downsampleScale));
        }
        p.putBoolean(KEY_DISPLAY_DOWNSAMPLE, displayDownsampling);
        flush();
    }

    private static void saveColor(Preferences p, String keyR, String keyG, String keyB, String keyA, Color color) {
        if (color == null) {
            return;
        }
        p.putInt(keyR, color.getRed());
        p.putInt(keyG, color.getGreen());
        p.putInt(keyB, color.getBlue());
        p.putInt(keyA, color.getAlpha());
    }

    public static double clampDownsample(double scale) {
        return Math.max(0.01, Math.min(8.0, scale));
    }

    /** Last directory used by Open/Save CSV choosers, or null. */
    public static File loadLastCsvDirectory() {
        return loadDirectory(KEY_LAST_CSV_DIR, KEY_LAST_DIR);
    }

    public static void saveLastCsvDirectory(File fileOrDirectory) {
        saveDirectory(KEY_LAST_CSV_DIR, fileOrDirectory);
    }

    /** Last directory used by object import choosers, or null. */
    public static File loadLastObjectImportDirectory() {
        return loadDirectory(KEY_LAST_OBJECT_DIR, KEY_LAST_DIR);
    }

    public static void saveLastObjectImportDirectory(File fileOrDirectory) {
        saveDirectory(KEY_LAST_OBJECT_DIR, fileOrDirectory);
    }

    private static File loadDirectory(String primaryKey, String fallbackKey) {
        Preferences p = prefs();
        String path = p.get(primaryKey, null);
        if ((path == null || path.isBlank()) && fallbackKey != null) {
            path = p.get(fallbackKey, null);
        }
        return normalizeDirectory(path);
    }

    private static File normalizeDirectory(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        File dir = new File(path);
        if (dir.isDirectory()) {
            return dir;
        }
        File parent = dir.getParentFile();
        return parent != null && parent.isDirectory() ? parent : null;
    }

    private static void saveDirectory(String key, File fileOrDirectory) {
        if (fileOrDirectory == null) {
            return;
        }
        File dir = fileOrDirectory.isDirectory() ? fileOrDirectory : fileOrDirectory.getParentFile();
        if (dir == null || !dir.isDirectory()) {
            return;
        }
        prefs().put(key, dir.getAbsolutePath());
        flush();
    }

    /** Last source nm/px used in Scale…, or null. */
    public static Double loadLastSourcePixelSizeNm() {
        double value = prefs().getDouble(KEY_LAST_SOURCE_NM, Double.NaN);
        if (!Double.isFinite(value) || value <= 0) {
            return null;
        }
        return value;
    }

    public static void saveLastSourcePixelSizeNm(double sourcePixelSizeNm) {
        if (!Double.isFinite(sourcePixelSizeNm) || sourcePixelSizeNm <= 0) {
            return;
        }
        prefs().putDouble(KEY_LAST_SOURCE_NM, sourcePixelSizeNm);
        flush();
    }

    public static String loadLastCsvPath() {
        String path = prefs().get(KEY_LAST_CSV, null);
        return path == null || path.isBlank() ? null : path;
    }

    public static void saveLastCsvPath(String path) {
        if (path == null || path.isBlank()) {
            return;
        }
        prefs().put(KEY_LAST_CSV, path);
        flush();
    }

    public static String loadLastSearchExpression() {
        return prefs().get(KEY_LAST_SEARCH, "");
    }

    public static SearchMode loadLastSearchMode() {
        return SearchMode.fromNameOrCode(prefs().get(KEY_LAST_SEARCH_MODE, "REPLACE"));
    }

    public static void saveLastSearch(String expression, SearchMode mode) {
        Preferences p = prefs();
        p.put(KEY_LAST_SEARCH, expression == null ? "" : expression);
        p.put(KEY_LAST_SEARCH_MODE, mode == null ? SearchMode.REPLACE.name() : mode.name());
        flush();
    }

    public static double loadTranslateStep() {
        return loadPositiveStep(KEY_TRANSLATE_STEP, DEFAULT_TRANSLATE_STEP);
    }

    public static double loadRotateStep() {
        return loadPositiveStep(KEY_ROTATE_STEP, DEFAULT_ROTATE_STEP);
    }

    public static void saveTranslateStep(double step) {
        savePositiveStep(KEY_TRANSLATE_STEP, step);
    }

    public static void saveRotateStep(double step) {
        savePositiveStep(KEY_ROTATE_STEP, step);
    }

    private static double loadPositiveStep(String key, double defaultValue) {
        double value = prefs().getDouble(key, defaultValue);
        if (!Double.isFinite(value) || value <= 0) {
            return defaultValue;
        }
        return value;
    }

    private static void savePositiveStep(String key, double step) {
        if (!Double.isFinite(step) || step <= 0) {
            return;
        }
        prefs().putDouble(key, step);
        flush();
    }

    /**
     * Sorted non-{@code x}/{@code y} column names used as the prefs lookup key.
     */
    public static String headerFingerprint(Collection<String> attributeKeys) {
        if (attributeKeys == null || attributeKeys.isEmpty()) {
            return "";
        }
        return attributeKeys.stream().sorted().reduce((a, b) -> a + KEY_SEP + b).orElse("");
    }

    /**
     * Default Open prefill: every taggable attribute column except {@code committed}
     * and discovered coordinate-pair columns.
     */
    public static List<String> suggestedActiveTagKeys(Collection<String> attributeKeys) {
        List<String> suggested = new ArrayList<>();
        for (String key : CoordPairColumns.taggableKeys(attributeKeys)) {
            if (!TagSearch.equalsIgnoreCaseCommitted(key)) {
                suggested.add(key);
            }
        }
        return suggested;
    }

    public static List<String> filterValid(Collection<String> attributeKeys, Collection<String> requested) {
        LinkedHashSet<String> known = new LinkedHashSet<>(CoordPairColumns.taggableKeys(attributeKeys));
        List<String> valid = new ArrayList<>();
        if (requested == null) {
            return valid;
        }
        for (String key : requested) {
            if (known.contains(key) && !valid.contains(key)) {
                valid.add(key);
            }
        }
        return valid;
    }

    /**
     * @return empty if this fingerprint has no usable prefs entry (show picker);
     *         otherwise the stored keys with unknown names dropped (may be empty)
     */
    public static Optional<List<String>> loadActiveTagKeys(Collection<String> attributeKeys) {
        String fingerprint = headerFingerprint(attributeKeys);
        String suffix = fingerprintHash(fingerprint);
        Preferences p = prefs();
        String storedFp = p.get(fpKey(suffix), null);
        String storedKeys = p.get(keysKey(suffix), null);
        if (storedFp == null || storedKeys == null || !fingerprint.equals(storedFp)) {
            return Optional.empty();
        }
        List<String> stored = splitKeys(storedKeys);
        List<String> valid = filterValid(attributeKeys, stored);
        if (!stored.isEmpty() && valid.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(valid);
    }

    public static void saveActiveTagKeys(Collection<String> attributeKeys, Collection<String> activeTagKeys) {
        String fingerprint = headerFingerprint(attributeKeys);
        String suffix = fingerprintHash(fingerprint);
        List<String> valid = filterValid(attributeKeys, activeTagKeys);
        Preferences p = prefs();
        p.put(fpKey(suffix), fingerprint);
        p.put(keysKey(suffix), String.join(KEY_SEP, valid));
        flush();
    }

    /**
     * @return empty if no prefs for this fingerprint; otherwise the stored XY suffix
     *         ({@code ""} = bare {@code x}/{@code y}). Caller still checks the pair exists.
     */
    public static Optional<String> loadXySuffix(Collection<String> attributeKeys) {
        String fingerprint = headerFingerprint(attributeKeys);
        String hash = fingerprintHash(fingerprint);
        Preferences p = prefs();
        String storedFp = p.get(xyFpKey(hash), null);
        String stored = p.get(xyKey(hash), null);
        if (storedFp == null || stored == null || !fingerprint.equals(storedFp)) {
            return Optional.empty();
        }
        return Optional.of(stored);
    }

    public static void saveXySuffix(Collection<String> attributeKeys, String xySuffix) {
        String fingerprint = headerFingerprint(attributeKeys);
        String hash = fingerprintHash(fingerprint);
        Preferences p = prefs();
        p.put(xyFpKey(hash), fingerprint);
        p.put(xyKey(hash), xySuffix == null ? "" : xySuffix);
        flush();
    }

    private static String fpKey(String suffix) {
        return "tags." + suffix + ".fp";
    }

    private static String keysKey(String suffix) {
        return "tags." + suffix;
    }

    private static String xyFpKey(String hash) {
        return "xy." + hash + ".fp";
    }

    private static String xyKey(String hash) {
        return "xy." + hash;
    }

    private static String fingerprintHash(String fingerprint) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(fingerprint.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(fingerprint.hashCode());
        }
    }

    private static List<String> splitKeys(String stored) {
        if (stored == null || stored.isEmpty()) {
            return List.of();
        }
        String[] parts = stored.split(KEY_SEP, -1);
        List<String> keys = new ArrayList<>(parts.length);
        for (String part : parts) {
            keys.add(part);
        }
        return keys;
    }

    private static void flush() {
        try {
            prefs.flush();
        } catch (Exception ignored) {
            // best-effort persistence
        }
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
