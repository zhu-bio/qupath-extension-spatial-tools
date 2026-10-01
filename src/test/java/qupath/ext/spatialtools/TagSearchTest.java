package qupath.ext.spatialtools;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TagSearchTest {

    @Test
    void parseKeyValueAndEmpty() {
        assertEquals(new TagSearch.Query("group", "A"), TagSearch.parse("group=A"));
        assertEquals(new TagSearch.Query("group", ""), TagSearch.parse("group="));
        assertEquals(new TagSearch.Query("id", " p1"), TagSearch.parse(" id= p1"));
    }

    @Test
    void requireActiveKeyErrors() {
        List<String> attrs = List.of("id", "group");
        List<String> active = List.of("group");
        assertEquals("group", TagSearch.requireActiveKey("group", active, attrs));
        assertEquals("group", TagSearch.requireActiveKey("GROUP", active, attrs));
        IllegalArgumentException inactive = assertThrows(IllegalArgumentException.class,
                () -> TagSearch.requireActiveKey("id", active, attrs));
        assertTrueContains(inactive.getMessage(), "not an active tag");
        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class,
                () -> TagSearch.requireActiveKey("nope", active, attrs));
        assertTrueContains(unknown.getMessage(), "Unknown");
    }

    @Test
    void parseRejectsMissingEquals() {
        assertThrows(IllegalArgumentException.class, () -> TagSearch.parse("group"));
        assertThrows(IllegalArgumentException.class, () -> TagSearch.parse(""));
    }

    private static void assertTrueContains(String text, String needle) {
        if (text == null || !text.contains(needle)) {
            throw new AssertionError("Expected '" + needle + "' in: " + text);
        }
    }
}
