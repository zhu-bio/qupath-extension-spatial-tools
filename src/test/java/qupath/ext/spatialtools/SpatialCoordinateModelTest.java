package qupath.ext.spatialtools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import qupath.ext.spatialtools.io.CsvCoordinateIO;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpatialCoordinateModelTest {

    @TempDir
    Path tempDir;

    @Test
    void openDoesNotScaleOrDropColumns() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        assertEquals(10, model.size());
        assertEquals(100.0, model.getPoint(0).getX());
        assertEquals(200.0, model.getPoint(0).getY());
        assertEquals(List.of("id", "group", "sample", "fov", "seurat_barcode"), model.getAttributeKeys());
        assertEquals("p1", model.getPoint(0).getAttribute("id"));
        assertFalse(model.isDirty());
        assertTrue(model.hasCurrentPath());
    }

    @Test
    void selectAllPointsReplacesSelectionAndIncludesOffImagePoints() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.selectInsideShape(new java.awt.geom.Rectangle2D.Double(90, 190, 20, 20));
        assertEquals(1, model.getSelectedCount());

        assertEquals(model.size(), model.selectAllPoints());
        assertEquals(model.size(), model.getSelectedCount());
        assertTrue(model.getSelectedIndices().get(model.size() - 1));
        assertFalse(model.isDirty());
        assertFalse(model.canUndo());
    }

    @Test
    void selectAllPointsOnEmptyModelIsSafe() {
        SpatialCoordinateModel model = new SpatialCoordinateModel();
        assertEquals(0, model.selectAllPoints());
        assertEquals(0, model.getSelectedCount());
    }

    @Test
    void uncheckedActiveKeysDoNotDropColumnsOnSave() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.setActiveTagKeys(List.of("group"));
        assertFalse(model.isDirty());
        model.clonePositions("work");
        Path out = tempDir.resolve("saved.csv");
        model.saveAs(out);
        String header = Files.readString(out).lines().findFirst().orElseThrow();
        assertEquals("x,y,id,group,sample,fov,seurat_barcode,x_work,y_work", header);
        var reread = CsvCoordinateIO.read(out);
        assertEquals("p4", reread.points().get(3).getAttribute("id"));
        assertFalse(Files.exists(tempDir.resolve("saved.meta.json")));
        assertFalse(Files.exists(tempDir.resolve("saved.json")));
    }

    @Test
    void deleteKeepsIdOnSurvivorsAndUndoRestoresPoints() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.selectInsideShape(new java.awt.geom.Rectangle2D.Double(90, 190, 70, 70));
        assertEquals(2, model.getSelectedCount());
        model.applyEdit(() -> model.deleteSelected());
        assertEquals(8, model.size());
        assertEquals("p3", model.getPoint(0).getAttribute("id"));
        assertTrue(model.isDirty());
        assertTrue(model.undo());
        assertEquals(10, model.size());
        assertEquals("p1", model.getPoint(0).getAttribute("id"));
        assertTrue(model.redo());
        assertEquals(8, model.size());
    }

    @Test
    void undoRedoAndRedoClearedOnNewEdit() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.selectInsideShape(new java.awt.geom.Rectangle2D.Double(90, 190, 20, 20));
        assertEquals(1, model.getSelectedCount());
        assertFalse(model.canUndo());
        assertFalse(model.canRedo());
        model.applyEdit(() -> model.translateSelected(10, 0));
        assertEquals(110.0, model.getPoint(0).getX());
        assertTrue(model.canUndo());
        assertFalse(model.canRedo());
        model.undo();
        assertEquals(100.0, model.getPoint(0).getX());
        assertTrue(model.canRedo());
        model.applyEdit(() -> model.translateSelected(5, 0));
        assertFalse(model.canRedo());
        assertEquals(105.0, model.getPoint(0).getX());
    }

    @Test
    void scaleAboutOriginAndCenterOnImage() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.applyEdit(() -> model.scaleAboutOrigin(2.0));
        assertEquals(200.0, model.getPoint(0).getX());
        assertEquals(400.0, model.getPoint(0).getY());
        assertTrue(model.anyPointOutsideImage(50, 50));
        assertFalse(model.anyPointOutsideImage(10_000, 10_000));
        model.applyEdit(() -> model.centerOnImage(1000, 800));
        var bounds = model.getBounds();
        assertEquals(500.0, bounds.getCenterX(), 1e-9);
        assertEquals(400.0, bounds.getCenterY(), 1e-9);
    }

    @Test
    void rotate180IsUndoable() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        double x0 = model.getPoint(0).getX();
        model.applyEdit(model::rotateAll180);
        assertTrue(model.getPoint(0).getX() != x0);
        model.undo();
        assertEquals(x0, model.getPoint(0).getX(), 1e-9);
    }

    @Test
    void mirrorSelectedLeftRightUsesSelectionBoundsAndIsUndoable() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.selectInsideShape(new java.awt.geom.Rectangle2D.Double(90, 190, 170, 170));
        assertEquals(4, model.getSelectedCount());

        model.applyEdit(model::mirrorSelectedLeftRight);

        assertEquals(250.0, model.getPoint(0).getX(), 1e-9);
        assertEquals(200.0, model.getPoint(0).getY(), 1e-9);
        assertEquals(100.0, model.getPoint(3).getX(), 1e-9);
        assertEquals(300.0, model.getPoint(4).getX(), 1e-9);
        assertTrue(model.isDirty());

        assertTrue(model.undo());
        assertEquals(100.0, model.getPoint(0).getX(), 1e-9);
        assertTrue(model.redo());
        assertEquals(250.0, model.getPoint(0).getX(), 1e-9);
    }

    @Test
    void searchActiveTagsWithModes() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.setActiveTagKeys(List.of("group", "sample"));
        int n = model.applySearch("group=A", SearchMode.REPLACE);
        assertEquals(3, n);
        assertEquals(3, model.getSelectedCount());
        model.applySearch("group=B", SearchMode.ADD);
        assertEquals(6, model.getSelectedCount());
        model.applySearch("group=A", SearchMode.REMOVE);
        assertEquals(3, model.getSelectedCount());
        model.applySearch("sample=s2", SearchMode.IN_SELECTION);
        assertEquals(3, model.getSelectedCount());
        assertThrows(IllegalArgumentException.class, () -> model.applySearch("id=p1", SearchMode.REPLACE));
        assertThrows(IllegalArgumentException.class, () -> model.applySearch("nope=x", SearchMode.REPLACE));
        model.applySearch("group=", SearchMode.REPLACE);
        assertEquals(0, model.getSelectedCount());
    }

    @Test
    void reselectIsNotDirtyAndNotOnUndoStack() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        model.applyEdit(() -> model.translateAll(1, 0));
        boolean canUndo = model.canUndo();
        model.setActiveTagKeys(List.of("id"));
        assertEquals(List.of("id"), model.getActiveTagKeys());
        assertEquals(canUndo, model.canUndo());
        assertTrue(model.isDirty());
        model.markClean();
        model.setActiveTagKeys(List.of("group"));
        assertFalse(model.isDirty());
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
