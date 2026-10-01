package qupath.ext.spatialtools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import qupath.ext.spatialtools.io.CsvCoordinateIO;

import java.awt.geom.Rectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TagModelTest {

    @TempDir
    Path tempDir;

    @Test
    void addKeyFillsAllPointsAndUndoRestoresSchema() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.clonePositions("work");
        model.markClean();
        model.applyEdit(() -> model.addAttributeKey("tissue_class", true));
        assertTrue(model.getAttributeKeys().contains("tissue_class"));
        assertTrue(model.getActiveTagKeys().contains("tissue_class"));
        for (int i = 0; i < model.size(); i++) {
            assertEquals("", model.getPoint(i).getAttribute("tissue_class"));
        }
        Path out = tempDir.resolve("with-key.csv");
        model.saveAs(out);
        assertTrue(Files.readString(out).lines().findFirst().orElseThrow().contains("tissue_class"));
        model.undo();
        assertFalse(model.getAttributeKeys().contains("tissue_class"));
        assertFalse(model.getActiveTagKeys().contains("tissue_class"));
        assertTrue(model.redo());
        assertEquals("", model.getPoint(0).getAttribute("tissue_class"));
    }

    @Test
    void editAndClearAffectSelectionOnly() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.applyEdit(() -> model.addAttributeKey("tissue_class", true));
        model.selectInsideShape(new Rectangle2D.Double(90, 190, 20, 20));
        assertEquals(1, model.getSelectedCount());
        model.applyEdit(() -> model.setTagOnSelection("tissue_class", "epidermis"));
        assertEquals("epidermis", model.getPoint(0).getAttribute("tissue_class"));
        assertEquals("", model.getPoint(1).getAttribute("tissue_class"));
        model.applyEdit(() -> model.setTagOnSelection("tissue_class", ""));
        assertEquals("", model.getPoint(0).getAttribute("tissue_class"));
    }

    @Test
    void deleteKeyRemovesDataFromAllPoints() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.applyEdit(() -> model.addAttributeKey("tissue_class", true));
        model.selectInsideShape(new Rectangle2D.Double(90, 190, 70, 70));
        model.applyEdit(() -> model.setTagOnSelection("tissue_class", "x"));
        model.applyEdit(() -> model.removeAttributeKey("tissue_class"));
        assertFalse(model.getAttributeKeys().contains("tissue_class"));
        assertFalse(model.getPoint(0).getAttributes().containsKey("tissue_class"));
        model.undo();
        assertEquals("x", model.getPoint(0).getAttribute("tissue_class"));
        assertEquals("x", model.getPoint(1).getAttribute("tissue_class"));
        assertEquals("", model.getPoint(2).getAttribute("tissue_class"));
    }

    @Test
    void multiSelectConflictAndEditWritesAll() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.selectInsideShape(new Rectangle2D.Double(90, 190, 70, 70));
        var view = model.getSelectionTagValue("group");
        assertTrue(view.hasSelection());
        assertFalse(view.conflict());
        assertEquals("A", view.value());
        model.selectInsideShape(new Rectangle2D.Double(90, 190, 200, 200));
        view = model.getSelectionTagValue("group");
        assertTrue(view.conflict());
        assertEquals(SpatialCoordinateModel.SelectionTagValue.CONFLICT_PLACEHOLDER, view.display());
        model.applyEdit(() -> model.setTagOnSelection("group", "merged"));
        assertEquals("merged", model.getPoint(0).getAttribute("group"));
        assertEquals("merged", model.getPoint(1).getAttribute("group"));
        assertEquals("merged", model.getPoint(2).getAttribute("group"));
    }

    @Test
    void rejectBlankReservedAndDuplicateKeys() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        assertThrows(IllegalArgumentException.class, () -> SpatialCoordinateModel.normalizeNewKey("  "));
        assertThrows(IllegalArgumentException.class, () -> SpatialCoordinateModel.normalizeNewKey("x"));
        assertThrows(IllegalArgumentException.class, () -> SpatialCoordinateModel.normalizeNewKey("Y"));
        assertThrows(IllegalArgumentException.class, () -> model.addAttributeKey("id", true));
    }

    @Test
    void assignUpdatesOnlyPointsInsideShapes() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.applyEdit(() -> {
            model.addAttributeKey("tissue_class", true);
            model.setTagInsideLabeledShapes("tissue_class", List.of(
                    new SpatialCoordinateModel.LabeledShape(
                            new Rectangle2D.Double(90, 190, 70, 70), "epidermis")));
        });
        assertEquals("epidermis", model.getPoint(0).getAttribute("tissue_class"));
        assertEquals("epidermis", model.getPoint(1).getAttribute("tissue_class"));
        assertEquals("", model.getPoint(2).getAttribute("tissue_class"));
    }

    @Test
    void autoAssignLastWinsOnOverlap() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.applyEdit(() -> {
            model.addAttributeKey("tissue_class", true);
            model.setTagInsideLabeledShapes("tissue_class", List.of(
                    new SpatialCoordinateModel.LabeledShape(
                            new Rectangle2D.Double(90, 190, 80, 80), "first"),
                    new SpatialCoordinateModel.LabeledShape(
                            new Rectangle2D.Double(140, 240, 80, 80), "second")));
        });
        assertEquals("first", model.getPoint(0).getAttribute("tissue_class"));
        assertEquals("second", model.getPoint(1).getAttribute("tissue_class"));
        assertEquals("second", model.getPoint(2).getAttribute("tissue_class"));
        assertEquals("", model.getPoint(3).getAttribute("tissue_class"));
    }

    @Test
    void detectNonEmptyValuesOnExistingKey() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        assertTrue(model.hasAnyNonEmptyValue("group"));
        model.applyEdit(() -> model.addAttributeKey("tissue_class", true));
        assertFalse(model.hasAnyNonEmptyValue("tissue_class"));
        assertThrows(IllegalArgumentException.class, () -> model.hasAnyNonEmptyValue("missing"));
    }

    @Test
    void distinctValuesPreserveFirstSeenOrder() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        assertEquals(List.of("A", "B", "C"), model.distinctValuesForKey("group"));
        assertThrows(IllegalArgumentException.class, () -> model.distinctValuesForKey("missing"));
    }

    @Test
    void tagEditThenTransformClearsRedo() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.applyEdit(() -> model.addAttributeKey("tissue_class", true));
        model.undo();
        assertTrue(model.canRedo());
        model.selectInsideShape(new Rectangle2D.Double(90, 190, 20, 20));
        model.applyEdit(() -> model.translateSelected(1, 0));
        assertFalse(model.canRedo());
        assertFalse(model.getAttributeKeys().contains("tissue_class"));
    }

    private SpatialCoordinateModel loadSynthetic() throws Exception {
        Path csv = tempDir.resolve("in.csv");
        try (var in = java.util.Objects.requireNonNull(getClass().getResourceAsStream("/synthetic_points.csv"))) {
            Files.copy(in, csv);
        }
        SpatialCoordinateModel model = new SpatialCoordinateModel();
        model.loadFromCsv(csv);
        return model;
    }
}
