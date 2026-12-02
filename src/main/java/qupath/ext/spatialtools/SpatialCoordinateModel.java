package qupath.ext.spatialtools;

import qupath.ext.spatialtools.io.CoordPairColumns;
import qupath.ext.spatialtools.io.CsvCoordinateIO;

import java.awt.Shape;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * In-memory spatial coordinates with selection, undo/redo, and rigid transforms.
 */
public class SpatialCoordinateModel {

    private static final int HISTORY_CAP = 50;

    private final List<SpatialPoint> points = new ArrayList<>();
    private final List<String> attributeKeys = new ArrayList<>();
    private final List<String> activeTagKeys = new ArrayList<>();
    private final BitSet selected = new BitSet();
    private boolean dirty = false;
    private String currentPath = "";
    private String xySuffix = "";
    private double[] origX = new double[0];
    private double[] origY = new double[0];
    private List<CoordPairColumns.CoordPair> xyPairs = List.of(new CoordPairColumns.CoordPair("", "x", "y"));
    private final List<DocumentSnapshot> undoStack = new ArrayList<>();
    private final List<DocumentSnapshot> redoStack = new ArrayList<>();

    /** Thrown when Save / Save As is attempted while the live source is bare {@code x}/{@code y}. */
    public static final class BareSourceSaveException extends IllegalStateException {
        public BareSourceSaveException() {
            super("Current XY source is bare x/y. Use Clone position… before Save.");
        }
    }

    public List<SpatialPoint> getPoints() {
        return List.copyOf(points);
    }

    /** Hot-path access without copying the point list. */
    public SpatialPoint getPoint(int index) {
        return points.get(index);
    }

    public int size() {
        return points.size();
    }

    public boolean isEmpty() {
        return points.isEmpty();
    }

    public boolean isDirty() {
        return dirty;
    }

    public void markClean() {
        dirty = false;
    }

    public String getCurrentPath() {
        return currentPath;
    }

    public boolean hasCurrentPath() {
        return currentPath != null && !currentPath.isBlank();
    }

    public List<String> getAttributeKeys() {
        return List.copyOf(attributeKeys);
    }

    public List<String> getActiveTagKeys() {
        return List.copyOf(activeTagKeys);
    }

    public String getXySuffix() {
        return xySuffix;
    }

    /** Status label: {@code (bare)} or the suffix only ({@code he}, {@code masson}). */
    public String getXySuffixLabel() {
        return xySuffix == null || xySuffix.isEmpty() ? "(bare)" : xySuffix;
    }

    public boolean isBareXySource() {
        return xySuffix == null || xySuffix.isEmpty();
    }

    public List<CoordPairColumns.CoordPair> getXyPairs() {
        return xyPairs;
    }

    /** Writable suffix pairs only (excludes bare {@code x}/{@code y}). */
    public List<CoordPairColumns.CoordPair> getXySuffixPairs() {
        return CoordPairColumns.suffixPairs(xyPairs);
    }

    /** Frozen bare {@code x} values from Open (same length as {@link #size()}). */
    public double[] getFrozenBareX() {
        return Arrays.copyOf(origX, origX.length);
    }

    /** Frozen bare {@code y} values from Open (same length as {@link #size()}). */
    public double[] getFrozenBareY() {
        return Arrays.copyOf(origY, origY.length);
    }

    /**
     * Change which attribute columns are active tags. Not a document-dirty edit
     * and not pushed on the undo stack (callers write Java prefs immediately).
     */
    public void setActiveTagKeys(Collection<String> keys) {
        activeTagKeys.clear();
        activeTagKeys.addAll(PointDisplayPrefs.filterValid(attributeKeys, keys));
    }

    public boolean isSelected(int index) {
        return selected.get(index);
    }

    public int getSelectedCount() {
        return selected.cardinality();
    }

    public BitSet getSelectedIndices() {
        return (BitSet) selected.clone();
    }

    public void clearSelection() {
        selected.clear();
    }

    /** Select every point, regardless of its coordinates or visibility in the image viewer. */
    public int selectAllPoints() {
        selected.clear();
        selected.set(0, points.size());
        return selected.cardinality();
    }

    /**
     * Load CSV coordinates verbatim (no scale / center). {@code activeTagKeys} defaults
     * to all attribute columns when null.
     */
    public void loadFromCsv(Path path) throws IOException {
        loadFromCsv(path, null);
    }

    public void loadFromCsv(Path path, Collection<String> activeTagKeys) throws IOException {
        replaceDocument(CsvCoordinateIO.read(path), path, activeTagKeys);
    }

    public void replaceDocument(CsvCoordinateIO.CsvDocument doc, Path path, Collection<String> activeKeys) {
        Objects.requireNonNull(doc, "doc");
        points.clear();
        for (SpatialPoint point : doc.points()) {
            points.add(point.copy());
        }
        attributeKeys.clear();
        attributeKeys.addAll(doc.attributeKeys());
        ensureUniformAttributes();
        refreshXyPairs();
        snapshotFrozenBareFromLive();
        xySuffix = "";
        if (activeKeys == null) {
            setActiveTagKeys(CoordPairColumns.taggableKeys(attributeKeys));
        } else {
            List<String> valid = PointDisplayPrefs.filterValid(attributeKeys, activeKeys);
            setActiveTagKeys(valid.isEmpty() && !attributeKeys.isEmpty() && hasUnknownOnly(activeKeys)
                    ? PointDisplayPrefs.suggestedActiveTagKeys(attributeKeys)
                    : valid);
        }
        selected.clear();
        undoStack.clear();
        redoStack.clear();
        currentPath = path == null ? "" : path.toAbsolutePath().toString();
        dirty = false;
    }

    private boolean hasUnknownOnly(Collection<String> requested) {
        return requested != null && !requested.isEmpty()
                && PointDisplayPrefs.filterValid(attributeKeys, requested).isEmpty();
    }

    private void ensureUniformAttributes() {
        for (SpatialPoint point : points) {
            for (String key : attributeKeys) {
                if (!point.getAttributes().containsKey(key)) {
                    point.setAttribute(key, "");
                }
            }
        }
    }

    private void refreshXyPairs() {
        xyPairs = CoordPairColumns.discoverPairs(attributeKeys);
    }

    private void snapshotFrozenBareFromLive() {
        origX = new double[points.size()];
        origY = new double[points.size()];
        for (int i = 0; i < points.size(); i++) {
            origX[i] = points.get(i).getX();
            origY[i] = points.get(i).getY();
        }
    }

    /**
     * Copy a non-bare pair into live {@code SpatialPoint} x/y.
     * Flushes the outgoing suffix first, then clears undo/redo (view switch = new edit context).
     * Does not change dirty by itself.
     */
    public void applyXySource(String suffix) {
        String want = suffix == null ? "" : suffix.trim();
        if (want.isEmpty()) {
            throw new IllegalArgumentException("Bare x/y cannot be selected as the live XY source.");
        }
        CoordPairColumns.CoordPair pair = CoordPairColumns.resolve(want, xyPairs)
                .orElseThrow(() -> new IllegalArgumentException("Unknown XY source suffix: '" + want + "'"));
        if (pair.isBare()) {
            throw new IllegalArgumentException("Bare x/y cannot be selected as the live XY source.");
        }
        if (!isBareXySource() && !xySuffix.equalsIgnoreCase(want)) {
            syncLiveIntoCurrentPairIfWritable();
        }
        for (int i = 0; i < points.size(); i++) {
            SpatialPoint point = points.get(i);
            point.setX(CoordPairColumns.parseNumeric(point.getAttribute(pair.xName()), pair.xName(), i));
            point.setY(CoordPairColumns.parseNumeric(point.getAttribute(pair.yName()), pair.yName(), i));
        }
        xySuffix = pair.suffix();
        clearEditHistory();
    }

    public boolean hasXyPair(String suffix) {
        return CoordPairColumns.hasPair(suffix, attributeKeys);
    }

    /**
     * Clone frozen bare {@code x}/{@code y} into {@code x_<suffix>}/{@code y_<suffix>}, switch live
     * source to that suffix, clear edit history, and mark dirty. Flushes the current suffix first
     * when leaving a writable source. Caller must confirm overwrite when {@link #hasXyPair(String)}
     * is true.
     */
    public void clonePositions(String rawSuffix) {
        String suffix = CoordPairColumns.validateSuffix(rawSuffix);
        if (!isBareXySource()) {
            syncLiveIntoCurrentPairIfWritable();
        }
        String xCol = CoordPairColumns.findExistingSpelling(attributeKeys, "x_" + suffix);
        String yCol = CoordPairColumns.findExistingSpelling(attributeKeys, "y_" + suffix);
        if (!attributeKeys.contains(xCol)) {
            attributeKeys.add(xCol);
            for (SpatialPoint point : points) {
                point.setAttribute(xCol, "");
            }
        }
        if (!attributeKeys.contains(yCol)) {
            attributeKeys.add(yCol);
            for (SpatialPoint point : points) {
                point.setAttribute(yCol, "");
            }
        }
        writeFrozenBareIntoPairColumns(xCol, yCol);
        refreshXyPairs();
        activeTagKeys.removeIf(key -> CoordPairColumns.isCoordPairColumn(key, xyPairs));
        // Load cloned pair without re-flushing the just-written bare columns as "outgoing"
        for (int i = 0; i < points.size(); i++) {
            SpatialPoint point = points.get(i);
            point.setX(CoordPairColumns.parseNumeric(point.getAttribute(xCol), xCol, i));
            point.setY(CoordPairColumns.parseNumeric(point.getAttribute(yCol), yCol, i));
        }
        xySuffix = suffix;
        clearEditHistory();
        dirty = true;
    }

    private void clearEditHistory() {
        undoStack.clear();
        redoStack.clear();
    }

    /** Sync live geometry into the current writable suffix pair; no-op if bare. */
    private void syncLiveIntoCurrentPairIfWritable() {
        if (isBareXySource()) {
            return;
        }
        CoordPairColumns.CoordPair pair = CoordPairColumns.resolve(xySuffix, xyPairs).orElse(null);
        if (pair == null || pair.isBare()) {
            return;
        }
        writeLiveIntoPairColumns(pair.xName(), pair.yName());
    }

    private void syncLiveIntoCurrentWritablePair() {
        if (isBareXySource()) {
            throw new BareSourceSaveException();
        }
        CoordPairColumns.CoordPair pair = CoordPairColumns.resolve(xySuffix, xyPairs)
                .orElseThrow(() -> new IllegalStateException("Current XY suffix is missing: " + xySuffix));
        writeLiveIntoPairColumns(pair.xName(), pair.yName());
    }

    private void writeFrozenBareIntoPairColumns(String xCol, String yCol) {
        for (int i = 0; i < points.size(); i++) {
            points.get(i).setAttribute(xCol, CoordPairColumns.formatCoord(origX[i]));
            points.get(i).setAttribute(yCol, CoordPairColumns.formatCoord(origY[i]));
        }
    }

    private void writeLiveIntoPairColumns(String xCol, String yCol) {
        for (SpatialPoint point : points) {
            point.setAttribute(xCol, CoordPairColumns.formatCoord(point.getX()));
            point.setAttribute(yCol, CoordPairColumns.formatCoord(point.getY()));
        }
    }

    /** After a geometry mutation: mark dirty and keep the current suffix columns in sync. */
    private void afterGeometryEdit() {
        dirty = true;
        syncLiveIntoCurrentPairIfWritable();
    }

    public void save() throws IOException {
        if (!hasCurrentPath()) {
            throw new IOException("No current path; use Save As");
        }
        syncLiveIntoCurrentWritablePair();
        CsvCoordinateIO.write(Path.of(currentPath), points, attributeKeys, origX, origY);
        dirty = false;
    }

    public void saveAs(Path path) throws IOException {
        Objects.requireNonNull(path, "path");
        syncLiveIntoCurrentWritablePair();
        CsvCoordinateIO.write(path, points, attributeKeys, origX, origY);
        currentPath = path.toAbsolutePath().toString();
        dirty = false;
    }

    public int selectInsideShape(Shape shape) {
        selected.clear();
        if (shape == null) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < points.size(); i++) {
            SpatialPoint point = points.get(i);
            if (shape.contains(point.getX(), point.getY())) {
                selected.set(i);
                count++;
            }
        }
        return count;
    }

    /**
     * Search on active tags. Does not dirty the document or touch undo/redo.
     *
     * @return number of points matching the expression (before applying the mode)
     */
    public int applySearch(String expression, SearchMode mode) {
        TagSearch.Query query = TagSearch.parse(expression);
        String key = TagSearch.requireActiveKey(query.key(), activeTagKeys, attributeKeys);
        BitSet matches = TagSearch.match(points, key, query.value());
        SearchMode resolved = mode == null ? SearchMode.REPLACE : mode;
        switch (resolved) {
            case REPLACE -> {
                selected.clear();
                selected.or(matches);
            }
            case ADD -> selected.or(matches);
            case REMOVE -> selected.andNot(matches);
            case IN_SELECTION -> selected.and(matches);
        }
        return matches.cardinality();
    }

    public Point2D getSelectionCentroid() {
        double sumX = 0;
        double sumY = 0;
        int count = 0;
        for (int i = selected.nextSetBit(0); i >= 0; i = selected.nextSetBit(i + 1)) {
            SpatialPoint point = points.get(i);
            sumX += point.getX();
            sumY += point.getY();
            count++;
        }
        if (count == 0) {
            return null;
        }
        return new Point2D.Double(sumX / count, sumY / count);
    }

    /**
     * Center of the axis-aligned bounding box of all points (not the mean of coordinates).
     */
    public Point2D getCentroid() {
        Rectangle2D bounds = getBounds();
        if (bounds == null) {
            return null;
        }
        return new Point2D.Double(bounds.getCenterX(), bounds.getCenterY());
    }

    /**
     * One mutating-edit API: clear redo, checkpoint, run {@code mutation}, mark dirty.
     * Callers that mutate incrementally (pan-drag) should use {@link #beginMutatingEdit()} once.
     */
    public void applyEdit(Runnable mutation) {
        Objects.requireNonNull(mutation, "mutation");
        beginMutatingEdit();
        mutation.run();
        dirty = true;
    }

    /** Clear redo and push a full-document checkpoint. Does not mark dirty. */
    public void beginMutatingEdit() {
        redoStack.clear();
        undoStack.add(DocumentSnapshot.capture(this));
        if (undoStack.size() > HISTORY_CAP) {
            undoStack.remove(0);
        }
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public boolean undo() {
        if (undoStack.isEmpty()) {
            return false;
        }
        if (redoStack.size() >= HISTORY_CAP) {
            redoStack.remove(0);
        }
        redoStack.add(DocumentSnapshot.capture(this));
        undoStack.remove(undoStack.size() - 1).restore(this);
        dirty = true;
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty()) {
            return false;
        }
        if (undoStack.size() >= HISTORY_CAP) {
            undoStack.remove(0);
        }
        undoStack.add(DocumentSnapshot.capture(this));
        redoStack.remove(redoStack.size() - 1).restore(this);
        dirty = true;
        return true;
    }

    public void applyRigidTransform(double tx, double ty, double angleRad) {
        Point2D centroid = getSelectionCentroid();
        if (centroid == null) {
            return;
        }
        applyRigidAbout(centroid.getX(), centroid.getY(), tx, ty, angleRad, true);
    }

    public void rotateAllAboutCentroid(double angleRad) {
        Point2D center = getCentroid();
        if (center == null || angleRad == 0) {
            return;
        }
        applyRigidAbout(center.getX(), center.getY(), 0, 0, angleRad, false);
    }

    public void rotateAll180() {
        rotateAllAboutCentroid(Math.PI);
    }

    private void applyRigidAbout(double cx, double cy, double tx, double ty, double angleRad,
                                 boolean selectedOnly) {
        double cos = Math.cos(angleRad);
        double sin = Math.sin(angleRad);
        if (selectedOnly) {
            for (int i = selected.nextSetBit(0); i >= 0; i = selected.nextSetBit(i + 1)) {
                rotatePoint(points.get(i), cx, cy, tx, ty, cos, sin);
            }
        } else {
            for (SpatialPoint point : points) {
                rotatePoint(point, cx, cy, tx, ty, cos, sin);
            }
        }
        afterGeometryEdit();
    }

    private static void rotatePoint(SpatialPoint point, double cx, double cy,
                                    double tx, double ty, double cos, double sin) {
        double dx = point.getX() - cx;
        double dy = point.getY() - cy;
        double rotatedX = dx * cos - dy * sin;
        double rotatedY = dx * sin + dy * cos;
        point.setX(cx + rotatedX + tx);
        point.setY(cy + rotatedY + ty);
    }

    public void translateSelected(double dx, double dy) {
        if (selected.isEmpty() || (dx == 0 && dy == 0)) {
            return;
        }
        for (int i = selected.nextSetBit(0); i >= 0; i = selected.nextSetBit(i + 1)) {
            SpatialPoint point = points.get(i);
            point.setX(point.getX() + dx);
            point.setY(point.getY() + dy);
        }
        afterGeometryEdit();
    }

    public void translateAll(double dx, double dy) {
        if (points.isEmpty() || (dx == 0 && dy == 0)) {
            return;
        }
        for (SpatialPoint point : points) {
            point.setX(point.getX() + dx);
            point.setY(point.getY() + dy);
        }
        afterGeometryEdit();
    }

    public void rotateSelectedAboutCentroid(double angleRad) {
        if (selected.isEmpty() || angleRad == 0) {
            return;
        }
        applyRigidTransform(0, 0, angleRad);
    }

    /** Mirror selected points left-to-right about the center of their X bounds. */
    public void mirrorSelectedLeftRight() {
        if (selected.isEmpty()) {
            return;
        }
        double minX = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        for (int i = selected.nextSetBit(0); i >= 0; i = selected.nextSetBit(i + 1)) {
            double x = points.get(i).getX();
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
        }
        double axisX = (minX + maxX) / 2.0;
        for (int i = selected.nextSetBit(0); i >= 0; i = selected.nextSetBit(i + 1)) {
            SpatialPoint point = points.get(i);
            point.setX(2.0 * axisX - point.getX());
        }
        afterGeometryEdit();
    }

    /** Scale all points about {@code (0, 0)}. */
    public void scaleAboutOrigin(double factor) {
        if (points.isEmpty() || !Double.isFinite(factor) || factor == 1.0) {
            return;
        }
        for (SpatialPoint point : points) {
            point.setX(point.getX() * factor);
            point.setY(point.getY() * factor);
        }
        afterGeometryEdit();
    }

    /** Translate so the cloud bbox center matches image center {@code (width/2, height/2)}. */
    public void centerOnImage(double imageWidth, double imageHeight) {
        Rectangle2D bounds = getBounds();
        if (bounds == null) {
            return;
        }
        double dx = imageWidth / 2.0 - bounds.getCenterX();
        double dy = imageHeight / 2.0 - bounds.getCenterY();
        translateAll(dx, dy);
    }

    public int deleteSelected() {
        int count = selected.cardinality();
        if (count == 0) {
            return 0;
        }
        double[] newOrigX = new double[points.size() - count];
        double[] newOrigY = new double[points.size() - count];
        int write = 0;
        for (int i = 0; i < points.size(); i++) {
            if (selected.get(i)) {
                continue;
            }
            newOrigX[write] = origX[i];
            newOrigY[write] = origY[i];
            write++;
        }
        for (int i = points.size() - 1; i >= 0; i--) {
            if (selected.get(i)) {
                points.remove(i);
            }
        }
        origX = newOrigX;
        origY = newOrigY;
        selected.clear();
        afterGeometryEdit();
        return count;
    }

    /**
     * Trim and reject blank, reserved {@code x}/{@code y}, or coord-pair column names.
     */
    public static String normalizeNewKey(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Key must not be blank.");
        }
        String key = raw.trim();
        if (CsvCoordinateIO.isReservedGeometry(key)) {
            throw new IllegalArgumentException("Key '" + key + "' is reserved for geometry.");
        }
        if (CoordPairColumns.isCoordPairColumnName(key)) {
            throw new IllegalArgumentException(
                    "Key '" + key + "' looks like a coordinate pair column; use Clone position….");
        }
        return key;
    }

    /**
     * Append a column on every point with {@code ""}. Typically also activates it for the tag panel.
     */
    public void addAttributeKey(String raw, boolean activate) {
        String key = normalizeNewKey(raw);
        if (attributeKeys.contains(key)) {
            throw new IllegalArgumentException("Key '" + key + "' already exists.");
        }
        attributeKeys.add(key);
        for (SpatialPoint point : points) {
            point.setAttribute(key, "");
        }
        if (activate && !activeTagKeys.contains(key)) {
            activeTagKeys.add(key);
        }
        dirty = true;
    }

    /** Drop a column from attributes and active tags on every point. */
    public boolean removeAttributeKey(String key) {
        if (key == null || !attributeKeys.contains(key)) {
            return false;
        }
        if (CoordPairColumns.isCoordPairColumn(key, xyPairs)) {
            throw new IllegalArgumentException(
                    "Cannot delete coordinate pair column '" + key + "'.");
        }
        attributeKeys.remove(key);
        activeTagKeys.remove(key);
        for (SpatialPoint point : points) {
            point.removeAttribute(key);
        }
        dirty = true;
        return true;
    }

    public int setTagOnSelection(String key, String value) {
        return setTagOnIndices(selected, key, value);
    }

    /** @return true if any point has a non-empty value for {@code key}. */
    public boolean hasAnyNonEmptyValue(String key) {
        if (!attributeKeys.contains(key)) {
            throw new IllegalArgumentException("Unknown key '" + key + "'.");
        }
        for (SpatialPoint point : points) {
            if (!point.getAttribute(key).isBlank()) {
                return true;
            }
        }
        return false;
    }

    /** @return distinct values for {@code key}, preserving first-seen order. */
    public List<String> distinctValuesForKey(String key) {
        if (!attributeKeys.contains(key)) {
            throw new IllegalArgumentException("Unknown key '" + key + "'.");
        }
        LinkedHashSet<String> values = new LinkedHashSet<>();
        for (SpatialPoint point : points) {
            values.add(point.getAttribute(key));
        }
        return List.copyOf(values);
    }

    public int setTagOnIndices(BitSet indices, String key, String value) {
        if (!attributeKeys.contains(key)) {
            throw new IllegalArgumentException("Unknown key '" + key + "'.");
        }
        if (indices == null || indices.isEmpty()) {
            return 0;
        }
        String resolved = value == null ? "" : value;
        int count = 0;
        for (int i = indices.nextSetBit(0); i >= 0; i = indices.nextSetBit(i + 1)) {
            if (i >= points.size()) {
                continue;
            }
            points.get(i).setAttribute(key, resolved);
            count++;
        }
        if (count > 0) {
            dirty = true;
        }
        return count;
    }

    /** Containment test without changing the current selection. */
    public BitSet indicesInsideShape(Shape shape) {
        BitSet bits = new BitSet();
        if (shape == null) {
            return bits;
        }
        for (int i = 0; i < points.size(); i++) {
            SpatialPoint point = points.get(i);
            if (shape.contains(point.getX(), point.getY())) {
                bits.set(i);
            }
        }
        return bits;
    }

    /**
     * Set {@code key} on points inside each shape. Later items overwrite earlier ones (last wins).
     *
     * @return number of distinct points written
     */
    public int setTagInsideLabeledShapes(String key, List<LabeledShape> items) {
        if (!attributeKeys.contains(key)) {
            throw new IllegalArgumentException("Unknown key '" + key + "'.");
        }
        BitSet touched = new BitSet();
        if (items == null) {
            return 0;
        }
        for (LabeledShape item : items) {
            if (item == null || item.shape() == null) {
                continue;
            }
            BitSet inside = indicesInsideShape(item.shape());
            setTagOnIndices(inside, key, item.value());
            touched.or(inside);
        }
        return touched.cardinality();
    }

    /**
     * Bulk-write resolved tag assignments. Invalid indices are ignored; later values are expected
     * to have been resolved by the caller before invoking this method.
     *
     * @return number of points written
     */
    public int setTagByMap(String key, Map<Integer, String> assignments) {
        if (!attributeKeys.contains(key)) {
            throw new IllegalArgumentException("Unknown key '" + key + "'.");
        }
        if (assignments == null || assignments.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (Map.Entry<Integer, String> entry : assignments.entrySet()) {
            Integer index = entry.getKey();
            if (index == null || index < 0 || index >= points.size()) {
                continue;
            }
            points.get(index).setAttribute(key, entry.getValue());
            count++;
        }
        if (count > 0) {
            dirty = true;
        }
        return count;
    }

    public SelectionTagValue getSelectionTagValue(String key) {
        if (selected.isEmpty()) {
            return SelectionTagValue.none();
        }
        String first = null;
        boolean started = false;
        for (int i = selected.nextSetBit(0); i >= 0; i = selected.nextSetBit(i + 1)) {
            String value = points.get(i).getAttribute(key);
            if (!started) {
                first = value;
                started = true;
            } else if (!Objects.equals(first, value)) {
                return SelectionTagValue.conflicting();
            }
        }
        return SelectionTagValue.common(first);
    }

    public boolean anyPointOutsideImage(double width, double height) {
        for (SpatialPoint point : points) {
            double x = point.getX();
            double y = point.getY();
            if (x < 0 || y < 0 || x >= width || y >= height) {
                return true;
            }
        }
        return false;
    }

    public Rectangle2D getBounds() {
        if (points.isEmpty()) {
            return null;
        }
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        for (SpatialPoint point : points) {
            minX = Math.min(minX, point.getX());
            minY = Math.min(minY, point.getY());
            maxX = Math.max(maxX, point.getX());
            maxY = Math.max(maxY, point.getY());
        }
        return new Rectangle2D.Double(minX, minY, maxX - minX, maxY - minY);
    }

    private record DocumentSnapshot(
            List<SpatialPoint> points,
            List<String> attributeKeys,
            List<String> activeTagKeys,
            BitSet selected,
            double[] origX,
            double[] origY,
            String xySuffix
    ) {
        static DocumentSnapshot capture(SpatialCoordinateModel model) {
            List<SpatialPoint> copy = new ArrayList<>(model.points.size());
            for (SpatialPoint point : model.points) {
                copy.add(point.copy());
            }
            return new DocumentSnapshot(
                    copy,
                    new ArrayList<>(model.attributeKeys),
                    new ArrayList<>(model.activeTagKeys),
                    (BitSet) model.selected.clone(),
                    Arrays.copyOf(model.origX, model.origX.length),
                    Arrays.copyOf(model.origY, model.origY.length),
                    model.xySuffix
            );
        }

        void restore(SpatialCoordinateModel model) {
            model.points.clear();
            for (SpatialPoint point : points) {
                model.points.add(point.copy());
            }
            model.attributeKeys.clear();
            model.attributeKeys.addAll(attributeKeys);
            model.activeTagKeys.clear();
            model.activeTagKeys.addAll(activeTagKeys);
            model.selected.clear();
            model.selected.or(selected);
            model.origX = Arrays.copyOf(origX, origX.length);
            model.origY = Arrays.copyOf(origY, origY.length);
            model.xySuffix = xySuffix == null ? "" : xySuffix;
            model.refreshXyPairs();
        }
    }

    /** Shape plus the tag value to write for points inside it. */
    public record LabeledShape(Shape shape, String value) {
    }

    /** How a tag value looks for the current selection. */
    public record SelectionTagValue(boolean hasSelection, boolean conflict, String value) {
        public static final String CONFLICT_PLACEHOLDER = "<different>";

        public static SelectionTagValue none() {
            return new SelectionTagValue(false, false, "");
        }

        public static SelectionTagValue common(String value) {
            return new SelectionTagValue(true, false, value == null ? "" : value);
        }

        public static SelectionTagValue conflicting() {
            return new SelectionTagValue(true, true, "");
        }

        public String display() {
            if (!hasSelection) {
                return "";
            }
            return conflict ? CONFLICT_PLACEHOLDER : value;
        }
    }
}
