package qupath.ext.spatialtools;

import org.locationtech.jts.awt.ShapeReader;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.geom.prep.PreparedGeometry;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;
import org.locationtech.jts.index.strtree.STRtree;

import java.awt.Shape;
import java.awt.geom.PathIterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * Fast spatial tag assignment using STRtree candidate search plus prepared annotation geometries.
 */
public final class SpatialTagAssigner {

    private static final GeometryFactory GEOMETRY_FACTORY = new GeometryFactory(new PrecisionModel(), 0);

    private SpatialTagAssigner() {
    }

    public static Map<Integer, String> assign(
            List<SpatialPoint> points,
            List<SpatialCoordinateModel.LabeledShape> shapes,
            IntConsumer progressCallback
    ) {
        return assign(points, shapes, progressCallback, () -> false);
    }

    public static Map<Integer, String> assign(
            List<SpatialPoint> points,
            List<SpatialCoordinateModel.LabeledShape> shapes,
            IntConsumer progressCallback,
            BooleanSupplier cancelled
    ) {
        List<SpatialPoint> safePoints = points == null ? List.of() : points;
        List<SpatialCoordinateModel.LabeledShape> safeShapes = shapes == null ? List.of() : shapes;
        IntConsumer progress = progressCallback == null ? i -> { } : progressCallback;
        BooleanSupplier isCancelled = cancelled == null ? () -> false : cancelled;

        STRtree tree = new STRtree();
        Point[] pointGeometries = new Point[safePoints.size()];
        for (int i = 0; i < safePoints.size(); i++) {
            if (isCancelled.getAsBoolean()) {
                return Map.of();
            }
            SpatialPoint point = safePoints.get(i);
            Point pointGeometry = GEOMETRY_FACTORY.createPoint(
                    new org.locationtech.jts.geom.Coordinate(point.getX(), point.getY()));
            pointGeometries[i] = pointGeometry;
            Envelope env = pointGeometry.getEnvelopeInternal();
            tree.insert(env, i);
        }
        tree.build();

        Map<Integer, String> assignments = new LinkedHashMap<>();
        for (int annotationIndex = 0; annotationIndex < safeShapes.size(); annotationIndex++) {
            if (isCancelled.getAsBoolean()) {
                return Map.of();
            }
            SpatialCoordinateModel.LabeledShape item = safeShapes.get(annotationIndex);
            progress.accept(annotationIndex);
            if (item == null || item.shape() == null) {
                continue;
            }
            Geometry geometry = toGeometry(item.shape());
            if (geometry == null || geometry.isEmpty()) {
                continue;
            }
            PreparedGeometry prepared = PreparedGeometryFactory.prepare(geometry);
            @SuppressWarnings("unchecked")
            List<Integer> candidates = tree.query(geometry.getEnvelopeInternal());
            for (Integer candidate : candidates) {
                if (candidate == null) {
                    continue;
                }
                Point pointGeometry = pointGeometries[candidate];
                if (pointGeometry != null && prepared.contains(pointGeometry)) {
                    assignments.put(candidate, Objects.toString(item.value(), ""));
                }
            }
        }
        progress.accept(safeShapes.size());
        return assignments;
    }

    public static boolean isClosedShape(Shape shape) {
        if (shape == null) {
            return false;
        }
        PathIterator iterator = shape.getPathIterator(null, 0.5);
        boolean inSubpath = false;
        while (!iterator.isDone()) {
            int segment = iterator.currentSegment(new double[6]);
            if (segment == PathIterator.SEG_MOVETO) {
                if (inSubpath) {
                    return false;
                }
                inSubpath = true;
            } else if (segment == PathIterator.SEG_CLOSE) {
                inSubpath = false;
            }
            iterator.next();
        }
        return !inSubpath;
    }

    public static Geometry toGeometry(Shape shape) {
        if (!isClosedShape(shape)) {
            return null;
        }
        return ShapeReader.read(shape.getPathIterator(null, 0.5), GEOMETRY_FACTORY);
    }
}
