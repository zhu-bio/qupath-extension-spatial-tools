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

class XySourceModelTest {

    @TempDir
    Path tempDir;

    @Test
    void applySourceLoadsPairAndRejectsBare() throws Exception {
        SpatialCoordinateModel model = loadMulti();
        assertEquals("(bare)", model.getXySuffixLabel());
        assertEquals(10.0, model.getPoint(0).getX());
        assertThrows(IllegalArgumentException.class, () -> model.applyXySource(""));
        assertThrows(IllegalArgumentException.class, () -> model.applyXySource(null));

        model.applyXySource("he");
        assertEquals("he", model.getXySuffix());
        assertEquals("he", model.getXySuffixLabel());
        assertEquals(100.0, model.getPoint(0).getX());
        assertEquals(200.0, model.getPoint(0).getY());
        assertFalse(model.isDirty());

        model.applyXySource("masson");
        assertEquals(300.0, model.getPoint(0).getX());
        assertEquals(400.0, model.getPoint(0).getY());
    }

    @Test
    void applyXySourceDoesNotClearDirty() throws Exception {
        SpatialCoordinateModel model = loadMulti();
        model.applyXySource("he");
        model.applyEdit(() -> model.translateAll(1, 0));
        assertTrue(model.isDirty());
        assertEquals(101.0, model.getPoint(0).getX());
        model.applyXySource("masson");
        assertTrue(model.isDirty());
        assertEquals(300.0, model.getPoint(0).getX());
    }

    @Test
    void geometryEditSyncsCurrentSuffixColumns() throws Exception {
        SpatialCoordinateModel model = loadMulti();
        model.applyXySource("he");
        model.applyEdit(() -> model.translateAll(50, 0));
        assertEquals("150", model.getPoint(0).getAttribute("x_he"));
        assertEquals("200", model.getPoint(0).getAttribute("y_he"));
        // other suffix untouched
        assertEquals("300", model.getPoint(0).getAttribute("x_masson"));
    }

    @Test
    void switchFlushesOutgoingAndClearsHistory() throws Exception {
        SpatialCoordinateModel model = loadMulti();
        model.applyXySource("masson");
        model.applyEdit(() -> model.translateAll(10, 0));
        assertTrue(model.canUndo());
        assertEquals(310.0, model.getPoint(0).getX());

        model.clonePositions("he");
        assertFalse(model.canUndo());
        assertFalse(model.canRedo());
        assertEquals(10.0, model.getPoint(0).getX()); // cloned bare
        assertEquals("310", model.getPoint(0).getAttribute("x_masson")); // flushed before clone
        assertEquals("10", model.getPoint(0).getAttribute("x_he"));

        model.applyEdit(() -> model.translateAll(1, 0));
        assertTrue(model.canUndo());
        model.applyXySource("masson");
        assertFalse(model.canUndo());
        assertEquals(310.0, model.getPoint(0).getX());
        assertEquals("11", model.getPoint(0).getAttribute("x_he"));
    }

    @Test
    void suffixPairsExcludeBare() throws Exception {
        assertEquals(2, loadMulti().getXySuffixPairs().size());
        assertEquals(0, loadBare().getXySuffixPairs().size());
        assertEquals(1, loadOneSuffix().getXySuffixPairs().size());
    }

    @Test
    void saveRefusesBareSource() throws Exception {
        SpatialCoordinateModel model = loadMulti();
        assertThrows(SpatialCoordinateModel.BareSourceSaveException.class, model::save);
        assertThrows(SpatialCoordinateModel.BareSourceSaveException.class,
                () -> model.saveAs(tempDir.resolve("out.csv")));
    }

    @Test
    void clonePositionsCopiesFrozenBareNotLive() throws Exception {
        SpatialCoordinateModel model = loadBare();
        assertEquals("(bare)", model.getXySuffixLabel());
        model.applyEdit(() -> model.translateAll(5, 7));
        assertEquals(15.0, model.getPoint(0).getX());
        model.clonePositions("he");
        assertTrue(model.isDirty());
        assertEquals("he", model.getXySuffix());
        assertTrue(model.getAttributeKeys().contains("x_he"));
        assertTrue(model.getAttributeKeys().contains("y_he"));
        // Clone from frozen bare, not live transforms
        assertEquals("10", model.getPoint(0).getAttribute("x_he"));
        assertEquals("20", model.getPoint(0).getAttribute("y_he"));
        // Live switched to cloned pair (= bare values)
        assertEquals(10.0, model.getPoint(0).getX());
        assertEquals(20.0, model.getPoint(0).getY());

        Path out = tempDir.resolve("aligned.csv");
        model.saveAs(out);
        var reread = CsvCoordinateIO.read(out);
        assertEquals(10.0, reread.points().get(0).getX());
        assertEquals(20.0, reread.points().get(0).getY());
        assertEquals("10", reread.points().get(0).getAttribute("x_he"));
        assertEquals("20", reread.points().get(0).getAttribute("y_he"));
    }

    @Test
    void hasXyPairDetectsExistingSuffix() throws Exception {
        SpatialCoordinateModel model = loadMulti();
        assertTrue(model.hasXyPair("he"));
        assertTrue(model.hasXyPair("masson"));
        assertFalse(model.hasXyPair("missing"));
    }

    @Test
    void clonePositionsOverwritesExistingPairWithBare() throws Exception {
        SpatialCoordinateModel model = loadMulti();
        model.applyXySource("he");
        model.applyEdit(() -> model.translateAll(1, 1));
        assertEquals(101.0, model.getPoint(0).getX());
        model.clonePositions("he");
        assertEquals("10", model.getPoint(0).getAttribute("x_he"));
        assertEquals("20", model.getPoint(0).getAttribute("y_he"));
        assertEquals(10.0, model.getPoint(0).getX());
    }

    @Test
    void afterTransformSaveUpdatesPairNotBare() throws Exception {
        SpatialCoordinateModel model = loadMulti();
        model.applyXySource("he");
        double bareX = model.getFrozenBareX()[0];
        model.applyEdit(() -> model.translateAll(50, 0));
        Path out = tempDir.resolve("he.csv");
        model.saveAs(out);
        var reread = CsvCoordinateIO.read(out);
        assertEquals(bareX, reread.points().get(0).getX());
        assertEquals("150", reread.points().get(0).getAttribute("x_he"));
        assertEquals("200", reread.points().get(0).getAttribute("y_he"));
    }

    @Test
    void rejectCoordPairKeysAndCannotDeleteThem() throws Exception {
        SpatialCoordinateModel model = loadMulti();
        assertThrows(IllegalArgumentException.class, () -> SpatialCoordinateModel.normalizeNewKey("x_he"));
        assertThrows(IllegalArgumentException.class, () -> model.removeAttributeKey("x_he"));
        assertTrue(model.getAttributeKeys().contains("x_he"));
    }

    @Test
    void deleteSelectedKeepsFrozenBareAligned() throws Exception {
        SpatialCoordinateModel model = loadBare();
        model.selectInsideShape(new java.awt.geom.Rectangle2D.Double(9, 19, 2, 2));
        assertEquals(1, model.getSelectedCount());
        model.applyEdit(() -> model.deleteSelected());
        assertEquals(1, model.size());
        assertEquals(1, model.getFrozenBareX().length);
        assertEquals(30.0, model.getFrozenBareX()[0]);
        model.undo();
        assertEquals(2, model.getFrozenBareX().length);
        assertEquals(10.0, model.getFrozenBareX()[0]);
    }

    private SpatialCoordinateModel loadMulti() throws Exception {
        Path csv = tempDir.resolve("multi.csv");
        Files.writeString(csv, """
                x,y,id,x_he,y_he,x_masson,y_masson
                10,20,p1,100,200,300,400
                30,40,p2,110,210,310,410
                """);
        SpatialCoordinateModel model = new SpatialCoordinateModel();
        model.loadFromCsv(csv);
        return model;
    }

    private SpatialCoordinateModel loadOneSuffix() throws Exception {
        Path csv = tempDir.resolve("one.csv");
        Files.writeString(csv, """
                x,y,id,x_masson,y_masson
                10,20,p1,300,400
                """);
        SpatialCoordinateModel model = new SpatialCoordinateModel();
        model.loadFromCsv(csv);
        return model;
    }

    private SpatialCoordinateModel loadBare() throws Exception {
        Path csv = tempDir.resolve("bare.csv");
        Files.writeString(csv, """
                x,y,id
                10,20,p1
                30,40,p2
                """);
        SpatialCoordinateModel model = new SpatialCoordinateModel();
        model.loadFromCsv(csv);
        return model;
    }
}
