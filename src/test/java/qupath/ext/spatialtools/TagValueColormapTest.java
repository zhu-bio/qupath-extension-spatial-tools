package qupath.ext.spatialtools;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TagValueColormapTest {

    @Test
    void assignsEveryValueIncludingEmptyAndIsStable() {
        List<String> values = List.of("A", "", "B");
        Color excluded = new Color(255, 255, 0);
        Map<String, Color> first = TagValueColormap.build(values, excluded);
        Map<String, Color> second = TagValueColormap.build(values, excluded);

        assertEquals(3, first.size());
        assertTrue(first.containsKey(""));
        assertEquals(first, second);
        assertEquals(List.copyOf(first.keySet()), values);
    }

    @Test
    void neverUsesExcludedSelectedRgb() {
        Color excluded = new Color(255, 255, 0, 240);
        List<String> values = new ArrayList<>();
        for (int i = 0; i < 29; i++) {
            values.add("v" + i);
        }
        Map<String, Color> map = TagValueColormap.build(values, excluded);
        assertEquals(29, map.size());
        for (Color color : map.values()) {
            assertFalse(TagValueColormap.tooClose(color, excluded),
                    "colormap entry too close to excluded selected color: " + color);
        }
    }

    @Test
    void twentyNineColorsHaveUsefulPairwiseSeparation() {
        Color excluded = new Color(255, 255, 0, 240);
        List<String> values = new ArrayList<>();
        for (int i = 0; i < 29; i++) {
            values.add("c" + i);
        }
        List<Color> colors = new ArrayList<>(TagValueColormap.build(values, excluded).values());
        double minDelta = Double.POSITIVE_INFINITY;
        for (int i = 0; i < colors.size(); i++) {
            for (int j = i + 1; j < colors.size(); j++) {
                minDelta = Math.min(minDelta, TagValueColormap.deltaE76(colors.get(i), colors.get(j)));
            }
        }
        // Equal-HSB at N=29 often dips below ~10 ΔE in the green band; Glasbey stays higher.
        assertTrue(minDelta >= 18.0, "min pairwise ΔE too small: " + minDelta);
    }

    @Test
    void singleValueStillAvoidsExcluded() {
        Color excluded = new Color(0, 0, 255); // first Glasbey entry
        Map<String, Color> map = TagValueColormap.build(List.of("only"), excluded);
        assertEquals(1, map.size());
        assertFalse(TagValueColormap.tooClose(map.get("only"), excluded));
        assertNotEquals(0, map.get("only").getRed() + map.get("only").getGreen()); // not pure blue
    }

    @Test
    void legendLabelMapsEmpty() {
        assertEquals("(empty)", TagValueColormap.legendLabel(""));
        assertEquals("(empty)", TagValueColormap.legendLabel(null));
        assertEquals("tumor", TagValueColormap.legendLabel("tumor"));
    }

    @Test
    void emptyInputYieldsEmptyMap() {
        assertTrue(TagValueColormap.build(List.of(), Color.YELLOW).isEmpty());
        assertTrue(TagValueColormap.build(null, Color.YELLOW).isEmpty());
    }

    @Test
    void differentOrdersProduceDifferentAssignments() {
        Color excluded = new Color(255, 255, 0);
        Map<String, Color> ab = TagValueColormap.build(List.of("A", "B"), excluded);
        Map<String, Color> ba = TagValueColormap.build(List.of("B", "A"), excluded);
        assertNotEquals(ab.get("A"), ba.get("A"));
    }

    @Test
    void extendsPastGlasbeyTable() {
        Color excluded = new Color(255, 255, 0);
        List<String> values = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            values.add("x" + i);
        }
        Map<String, Color> map = TagValueColormap.build(values, excluded);
        assertEquals(40, map.size());
    }
}
