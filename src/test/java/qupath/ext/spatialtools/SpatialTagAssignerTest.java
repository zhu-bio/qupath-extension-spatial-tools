package qupath.ext.spatialtools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class SpatialTagAssignerTest {

    @TempDir
    Path tempDir;

    @Test
    void autoAssignLastWinsOnOverlap() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();

        Map<Integer, String> assignments = SpatialTagAssigner.assign(
                model.getPoints(),
                List.of(
                        new SpatialCoordinateModel.LabeledShape(
                                new Rectangle2D.Double(90, 190, 80, 80), "first"),
                        new SpatialCoordinateModel.LabeledShape(
                                new Rectangle2D.Double(140, 240, 80, 80), "second")),
                null
        );

        model.applyEdit(() -> {
            model.addAttributeKey("tissue_class", true);
            model.setTagByMap("tissue_class", assignments);
        });

        assertEquals("first", model.getPoint(0).getAttribute("tissue_class"));
        assertEquals("second", model.getPoint(1).getAttribute("tissue_class"));
        assertEquals("second", model.getPoint(2).getAttribute("tissue_class"));
        assertEquals("", model.getPoint(3).getAttribute("tissue_class"));
    }

    @Test
    void nonClosedShapeIsDetectedAndSkipped() throws Exception {
        SpatialCoordinateModel model = loadSynthetic();
        Path2D.Double openPath = new Path2D.Double();
        openPath.moveTo(90, 190);
        openPath.lineTo(170, 190);
        openPath.lineTo(170, 270);

        assertFalse(SpatialTagAssigner.isClosedShape(openPath));
        assertNull(SpatialTagAssigner.toGeometry(openPath));

        Map<Integer, String> assignments = SpatialTagAssigner.assign(
                model.getPoints(),
                List.of(new SpatialCoordinateModel.LabeledShape(openPath, "ignored")),
                null
        );

        assertEquals(Map.of(), assignments);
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
