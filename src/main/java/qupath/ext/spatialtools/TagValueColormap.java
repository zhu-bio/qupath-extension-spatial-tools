package qupath.ext.spatialtools;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Categorical palette for tag colorize. Uses the Glasbey 32-color table
 * (Polychrome / Glasbey et al. 2007; white omitted) so ~30 classes stay
 * perceptually separated — unlike equal HSB steps.
 */
public final class TagValueColormap {

    private static final int ALPHA = 220;
    /** CIE76 ΔE below this vs Settings selected color → skip swatch. */
    private static final double EXCLUDE_DELTA_E = 22.0;
    /** Golden-angle step for palette extension past the Glasbey table. */
    private static final float GOLDEN_ANGLE = 0.61803398875f;

    /**
     * Glasbey RGB (Polychrome {@code glasbey.txt}), skipping leading white.
     * Order is the paper's sequential max-min distance order.
     */
    private static final int[][] GLASBEY_RGB = {
            {0, 0, 255},
            {255, 0, 0},
            {0, 255, 0},
            {0, 0, 51},
            {255, 0, 182},
            {0, 83, 0},
            {255, 211, 0},
            {0, 159, 255},
            {154, 77, 66},
            {0, 255, 190},
            {120, 63, 193},
            {31, 150, 152},
            {255, 172, 253},
            {177, 204, 113},
            {241, 8, 92},
            {254, 143, 66},
            {221, 0, 255},
            {32, 26, 1},
            {114, 0, 85},
            {118, 108, 149},
            {2, 173, 36},
            {200, 255, 0},
            {136, 108, 0},
            {255, 183, 159},
            {133, 133, 103},
            {161, 3, 0},
            {20, 249, 255},
            {0, 71, 158},
            {220, 94, 147},
            {147, 212, 255},
            {0, 76, 255},
    };

    private TagValueColormap() {
    }

    /**
     * Build a stable value→color map in first-seen order of {@code values}.
     * Generated colors stay perceptually away from {@code excludedSelected}.
     */
    public static Map<String, Color> build(List<String> values, Color excludedSelected) {
        if (values == null || values.isEmpty()) {
            return Map.of();
        }
        List<Color> palette = buildPalette(values.size(), excludedSelected);
        LinkedHashMap<String, Color> map = new LinkedHashMap<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            String value = values.get(i) == null ? "" : values.get(i);
            map.put(value, palette.get(i));
        }
        return Collections.unmodifiableMap(map);
    }

    /** Visible for tests: palette length equals requested count. */
    static List<Color> buildPalette(int count, Color excludedSelected) {
        if (count <= 0) {
            return List.of();
        }
        List<Color> out = new ArrayList<>(count);
        int glasbeyIndex = 0;
        int generated = 0;
        int guard = 0;
        while (out.size() < count && guard++ < count * 64) {
            Color candidate;
            if (glasbeyIndex < GLASBEY_RGB.length) {
                int[] rgb = GLASBEY_RGB[glasbeyIndex++];
                candidate = rgba(rgb[0], rgb[1], rgb[2]);
            } else {
                candidate = generatedExtension(generated++);
            }
            if (tooClose(candidate, excludedSelected)) {
                continue;
            }
            out.add(candidate);
        }
        while (out.size() < count) {
            // Last resort: force distinct-ish RGB even if near excluded.
            int i = out.size();
            out.add(rgba((37 * i) % 256, (67 * i + 40) % 256, (97 * i + 80) % 256));
        }
        return List.copyOf(out);
    }

    private static Color generatedExtension(int index) {
        float hue = wrapHue(index * GOLDEN_ANGLE);
        float saturation = (index % 3 == 0) ? 0.88f : 0.72f;
        float brightness = (index % 2 == 0) ? 0.95f : 0.62f;
        int rgb = Color.HSBtoRGB(hue, saturation, brightness);
        return rgba((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    private static Color rgba(int r, int g, int b) {
        return new Color(clampByte(r), clampByte(g), clampByte(b), ALPHA);
    }

    static boolean tooClose(Color a, Color b) {
        if (a == null || b == null) {
            return false;
        }
        if (rgbEquals(a, b)) {
            return true;
        }
        return deltaE76(a, b) < EXCLUDE_DELTA_E;
    }

    static boolean rgbEquals(Color a, Color b) {
        if (a == null || b == null) {
            return false;
        }
        return a.getRed() == b.getRed()
                && a.getGreen() == b.getGreen()
                && a.getBlue() == b.getBlue();
    }

    /** CIE76 ΔE in Lab (D65). */
    static double deltaE76(Color a, Color b) {
        double[] labA = rgbToLab(a.getRed(), a.getGreen(), a.getBlue());
        double[] labB = rgbToLab(b.getRed(), b.getGreen(), b.getBlue());
        double dL = labA[0] - labB[0];
        double da = labA[1] - labB[1];
        double db = labA[2] - labB[2];
        return Math.sqrt(dL * dL + da * da + db * db);
    }

    private static double[] rgbToLab(int r, int g, int b) {
        double rr = pivotRgb(r / 255.0);
        double gg = pivotRgb(g / 255.0);
        double bb = pivotRgb(b / 255.0);
        // sRGB D65 → XYZ
        double x = rr * 0.4124564 + gg * 0.3575761 + bb * 0.1804375;
        double y = rr * 0.2126729 + gg * 0.7151522 + bb * 0.0721750;
        double z = rr * 0.0193339 + gg * 0.1191920 + bb * 0.9503041;
        // D65 white
        double fx = pivotXyz(x / 0.95047);
        double fy = pivotXyz(y / 1.00000);
        double fz = pivotXyz(z / 1.08883);
        double L = 116.0 * fy - 16.0;
        double A = 500.0 * (fx - fy);
        double B = 200.0 * (fy - fz);
        return new double[]{L, A, B};
    }

    private static double pivotRgb(double u) {
        return u <= 0.04045 ? u / 12.92 : Math.pow((u + 0.055) / 1.055, 2.4);
    }

    private static double pivotXyz(double u) {
        return u > 0.008856 ? Math.cbrt(u) : (7.787 * u + 16.0 / 116.0);
    }

    private static float wrapHue(float hue) {
        float h = hue % 1f;
        return h < 0f ? h + 1f : h;
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }

    /** Legend label for a raw attribute value ({@code ""} → {@code (empty)}). */
    public static String legendLabel(String value) {
        if (value == null || value.isEmpty()) {
            return "(empty)";
        }
        return value;
    }
}
