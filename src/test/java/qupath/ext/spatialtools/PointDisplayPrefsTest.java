package qupath.ext.spatialtools;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PointDisplayPrefsTest {

    private Preferences node;

    @BeforeEach
    void isolatePrefs() {
        node = Preferences.userRoot().node("qupath/ext/spatialtools/test-" + UUID.randomUUID());
        PointDisplayPrefs.setPrefsForTesting(node);
    }

    @AfterEach
    void restorePrefs() throws Exception {
        PointDisplayPrefs.setPrefsForTesting(null);
        node.removeNode();
    }

    @Test
    void missingPrefsMeansPickerThenSecondOpenSkips() {
        List<String> headers = List.of("id", "group", "sample");
        assertTrue(PointDisplayPrefs.loadActiveTagKeys(headers).isEmpty());

        PointDisplayPrefs.saveActiveTagKeys(headers, List.of("group", "sample"));
        Optional<List<String>> loaded = PointDisplayPrefs.loadActiveTagKeys(headers);
        assertEquals(List.of("group", "sample"), loaded.orElseThrow());

        Optional<List<String>> shuffled = PointDisplayPrefs.loadActiveTagKeys(List.of("sample", "id", "group"));
        assertEquals(List.of("group", "sample"), shuffled.orElseThrow());
    }

    @Test
    void unknownStoredKeysIgnoredAndAllUnknownShowsPicker() throws Exception {
        List<String> headers = List.of("id", "group");
        PointDisplayPrefs.saveActiveTagKeys(headers, List.of("group"));
        for (String key : node.keys()) {
            if (key.startsWith("tags.") && !key.endsWith(".fp")) {
                node.put(key, "group\ngone");
            }
        }
        assertEquals(List.of("group"), PointDisplayPrefs.loadActiveTagKeys(headers).orElseThrow());

        for (String key : node.keys()) {
            if (key.startsWith("tags.") && !key.endsWith(".fp")) {
                node.put(key, "nope");
            }
        }
        assertTrue(PointDisplayPrefs.loadActiveTagKeys(headers).isEmpty());
    }

    @Test
    void emptySelectionIsStoredAndDoesNotForcePicker() {
        List<String> headers = List.of("id", "group");
        PointDisplayPrefs.saveActiveTagKeys(headers, List.of());
        assertEquals(List.of(), PointDisplayPrefs.loadActiveTagKeys(headers).orElseThrow());
    }

    @Test
    void suggestedDropsCommittedAndCoordPairs() {
        assertEquals(
                List.of("id", "group"),
                PointDisplayPrefs.suggestedActiveTagKeys(List.of("id", "group", "committed", "x_he", "y_he")));
    }

    @Test
    void xySuffixRoundTripIncludingBare() {
        List<String> headers = List.of("id", "x_he", "y_he");
        assertTrue(PointDisplayPrefs.loadXySuffix(headers).isEmpty());

        PointDisplayPrefs.saveXySuffix(headers, "he");
        assertEquals("he", PointDisplayPrefs.loadXySuffix(headers).orElseThrow());

        PointDisplayPrefs.saveXySuffix(headers, "");
        assertEquals("", PointDisplayPrefs.loadXySuffix(headers).orElseThrow());

        assertTrue(PointDisplayPrefs.loadXySuffix(List.of("id", "group")).isEmpty());
    }

    @Test
    void fingerprintIgnoresColumnOrder() {
        assertEquals(
                PointDisplayPrefs.headerFingerprint(List.of("id", "group")),
                PointDisplayPrefs.headerFingerprint(List.of("group", "id")));
    }

    @Test
    void lastSearchRoundtrip() {
        PointDisplayPrefs.saveLastSearch("group=A", SearchMode.ADD);
        assertEquals("group=A", PointDisplayPrefs.loadLastSearchExpression());
        assertEquals(SearchMode.ADD, PointDisplayPrefs.loadLastSearchMode());
    }

    @Test
    void transformStepsDefaultAndRoundtrip() {
        assertEquals(PointDisplayPrefs.DEFAULT_TRANSLATE_STEP, PointDisplayPrefs.loadTranslateStep());
        assertEquals(PointDisplayPrefs.DEFAULT_ROTATE_STEP, PointDisplayPrefs.loadRotateStep());

        PointDisplayPrefs.saveTranslateStep(2.5);
        PointDisplayPrefs.saveRotateStep(0.25);
        assertEquals(2.5, PointDisplayPrefs.loadTranslateStep());
        assertEquals(0.25, PointDisplayPrefs.loadRotateStep());

        PointDisplayPrefs.saveTranslateStep(-1);
        PointDisplayPrefs.saveRotateStep(0);
        assertEquals(2.5, PointDisplayPrefs.loadTranslateStep());
        assertEquals(0.25, PointDisplayPrefs.loadRotateStep());
    }

    @Test
    void selectedColorDefaultsToYellowAndRoundtrips() {
        java.awt.Color loaded = PointDisplayPrefs.loadSelectedColor();
        assertEquals(255, loaded.getRed());
        assertEquals(255, loaded.getGreen());
        assertEquals(0, loaded.getBlue());
        assertEquals(240, loaded.getAlpha());

        java.awt.Color custom = new java.awt.Color(128, 64, 32, 200);
        PointDisplayPrefs.save(
                PointDisplayPrefs.loadPointColor(),
                custom,
                PointDisplayPrefs.loadPointSizeScale(),
                PointDisplayPrefs.loadDownsampleScale(),
                PointDisplayPrefs.loadDisplayDownsampling());

        java.awt.Color roundtrip = PointDisplayPrefs.loadSelectedColor();
        assertEquals(custom.getRed(), roundtrip.getRed());
        assertEquals(custom.getGreen(), roundtrip.getGreen());
        assertEquals(custom.getBlue(), roundtrip.getBlue());
        assertEquals(custom.getAlpha(), roundtrip.getAlpha());
    }
}
