package qupath.ext.spatialtools.io;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoordPairColumnsTest {

    @Test
    void suffixPairsExcludeBare() {
        var all = CoordPairColumns.discoverPairs(List.of("id", "x_he", "y_he", "x_masson", "y_masson"));
        var suffixes = CoordPairColumns.suffixPairs(all);
        assertEquals(2, suffixes.size());
        assertEquals("he", suffixes.get(0).suffix());
        assertEquals("masson", suffixes.get(1).suffix());
        assertEquals(0, CoordPairColumns.suffixPairs(List.of("id", "group")).size());
    }

    @Test
    void discoverBareFirstThenMatchingPairs() {
        var pairs = CoordPairColumns.discoverPairs(List.of("id", "x_he", "y_he", "x_masson", "group", "y_masson"));
        assertEquals(3, pairs.size());
        assertEquals("", pairs.get(0).suffix());
        assertEquals("he", pairs.get(1).suffix());
        assertEquals("x_he", pairs.get(1).xName());
        assertEquals("y_he", pairs.get(1).yName());
        assertEquals("masson", pairs.get(2).suffix());
        assertEquals("xy: he", "xy: " + pairs.get(1).label());
        assertEquals("(bare)", pairs.get(0).label());
    }

    @Test
    void unpairedSuffixColumnsStayAttributes() {
        var pairs = CoordPairColumns.discoverPairs(List.of("x_he", "id", "y_other"));
        assertEquals(1, pairs.size());
        assertTrue(pairs.get(0).isBare());
        assertFalse(CoordPairColumns.isCoordPairColumn("x_he", pairs));
    }

    @Test
    void caseInsensitiveMatchPreservesSpelling() {
        var pairs = CoordPairColumns.discoverPairs(List.of("X_HE", "Y_HE"));
        assertEquals(2, pairs.size());
        assertEquals("HE", pairs.get(1).suffix());
        assertEquals("X_HE", pairs.get(1).xName());
        assertEquals("Y_HE", pairs.get(1).yName());
        assertEquals("HE", CoordPairColumns.resolve("he", pairs).orElseThrow().suffix());
    }

    @Test
    void resolveAndHasPair() {
        var pairs = CoordPairColumns.discoverPairs(List.of("x_1", "y_1"));
        assertTrue(CoordPairColumns.resolve("", pairs).isPresent());
        assertTrue(CoordPairColumns.resolve("1", pairs).isPresent());
        assertTrue(CoordPairColumns.resolve("missing", pairs).isEmpty());
        assertTrue(CoordPairColumns.hasPair("1", List.of("x_1", "y_1")));
        assertFalse(CoordPairColumns.hasPair("1", List.of("x_1")));
        assertFalse(CoordPairColumns.hasPair("", List.of("x_1", "y_1")));
    }

    @Test
    void taggableKeysExcludePairColumns() {
        assertEquals(
                List.of("id", "group"),
                CoordPairColumns.taggableKeys(List.of("id", "x_he", "y_he", "group")));
    }

    @Test
    void validateSuffix() {
        assertEquals("he", CoordPairColumns.validateSuffix(" he "));
        assertEquals("masson_1", CoordPairColumns.validateSuffix("masson_1"));
        assertThrows(IllegalArgumentException.class, () -> CoordPairColumns.validateSuffix(""));
        assertThrows(IllegalArgumentException.class, () -> CoordPairColumns.validateSuffix("he-1"));
    }
}
