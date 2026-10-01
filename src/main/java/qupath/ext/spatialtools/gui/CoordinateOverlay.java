package qupath.ext.spatialtools.gui;

import qupath.ext.spatialtools.PointDisplayPrefs;
import qupath.ext.spatialtools.SpatialCoordinateModel;
import qupath.ext.spatialtools.SpatialPoint;
import qupath.lib.gui.viewer.OverlayOptions;
import qupath.lib.gui.viewer.overlays.AbstractOverlay;
import qupath.lib.images.ImageData;
import qupath.lib.regions.ImageRegion;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.BitSet;
import java.util.Collections;
import java.util.Map;

/**
 * Overlay that draws spatial coordinates with level-of-detail subsampling.
 *
 * <p>Do not cull with {@code ImageRegion.intersects(x, y, 0, 0)} — zero-sized boxes
 * always miss. Use explicit bounds checks instead.
 */
public class CoordinateOverlay extends AbstractOverlay {

    private SpatialCoordinateModel model;
    private Color pointColor;
    private Color selectedColor;
    /** Multiplier on on-screen point radius (1 = default). */
    private double pointSizeScale;
    /** Multiplier on viewer downsample for LOD density (1 = default; higher = fewer points). */
    private double downsampleScale;
    /** When true, apply LOD grid/stride; when false, draw every in-view point. */
    private boolean displayDownsampling;
    private String colorizeKey;
    private Map<String, Color> colorByValue = Map.of();

    public CoordinateOverlay(OverlayOptions options) {
        super(options);
        this.pointColor = PointDisplayPrefs.loadPointColor();
        this.selectedColor = PointDisplayPrefs.loadSelectedColor();
        this.pointSizeScale = PointDisplayPrefs.loadPointSizeScale();
        this.downsampleScale = PointDisplayPrefs.loadDownsampleScale();
        this.displayDownsampling = PointDisplayPrefs.loadDisplayDownsampling();
    }

    public void setModel(SpatialCoordinateModel model) {
        this.model = model;
    }

    public Color getPointColor() {
        return pointColor;
    }

    public void setPointColor(Color pointColor) {
        if (pointColor != null) {
            this.pointColor = pointColor;
        }
    }

    public Color getSelectedColor() {
        return selectedColor;
    }

    public void setSelectedColor(Color selectedColor) {
        if (selectedColor != null) {
            this.selectedColor = selectedColor;
        }
    }

    public double getPointSizeScale() {
        return pointSizeScale;
    }

    public void setPointSizeScale(double pointSizeScale) {
        if (Double.isFinite(pointSizeScale) && pointSizeScale > 0) {
            this.pointSizeScale = Math.max(0.25, Math.min(8.0, pointSizeScale));
        }
    }

    public double getDownsampleScale() {
        return downsampleScale;
    }

    public void setDownsampleScale(double downsampleScale) {
        if (Double.isFinite(downsampleScale) && downsampleScale > 0) {
            this.downsampleScale = PointDisplayPrefs.clampDownsample(downsampleScale);
        }
    }

    public boolean isDisplayDownsampling() {
        return displayDownsampling;
    }

    public void setDisplayDownsampling(boolean displayDownsampling) {
        this.displayDownsampling = displayDownsampling;
    }

    public String getColorizeKey() {
        return colorizeKey;
    }

    public Map<String, Color> getColorByValue() {
        return colorByValue;
    }

    /** Paint unselected points by attribute value for {@code key}. */
    public void setColorize(String key, Map<String, Color> map) {
        if (key == null || map == null) {
            clearColorize();
            return;
        }
        this.colorizeKey = key;
        this.colorByValue = Collections.unmodifiableMap(Map.copyOf(map));
    }

    public void clearColorize() {
        this.colorizeKey = null;
        this.colorByValue = Map.of();
    }

    /** Persist current color/size/downsample prefs. */
    public void saveDisplayPrefs() {
        PointDisplayPrefs.save(pointColor, selectedColor, pointSizeScale, downsampleScale, displayDownsampling);
    }

    @Override
    public void paintOverlay(Graphics2D g2d, ImageRegion imageRegion, double downsampleFactor,
                             ImageData<BufferedImage> imageData, boolean paintCompletely) {
        if (!isVisible() || model == null || model.isEmpty()) {
            return;
        }

        Graphics2D g = (Graphics2D) g2d.create();
        setAlphaComposite(g);
        boolean closeZoom = downsampleFactor < 4.0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                closeZoom ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF);

        double baseRadius = Math.max(downsampleFactor * 1.75, closeZoom ? 2.5 : downsampleFactor * 1.25);
        double radius = baseRadius * pointSizeScale;
        double diameter = radius * 2.0;

        BitSet selected = model.getSelectedIndices();
        int total = model.size();
        double minX = imageRegion.getX();
        double minY = imageRegion.getY();
        double maxX = minX + imageRegion.getWidth();
        double maxY = minY + imageRegion.getHeight();
        Ellipse2D ellipse = new Ellipse2D.Double();

        if (!displayDownsampling) {
            paintAllInView(g, ellipse, selected, total, minX, minY, maxX, maxY, radius, diameter);
            g.dispose();
            return;
        }

        double lod = downsampleFactor * downsampleScale;
        double cellSize = Math.max(radius * 2.0, lod * 6.0);
        int maxPoints = estimateMaxDrawPoints(lod);

        java.util.HashMap<Long, Integer> grid = new java.util.HashMap<>(
                Math.min(65536, Math.max(256, maxPoints * 2)));
        java.util.ArrayList<Integer> selectedInView = new java.util.ArrayList<>();

        for (int i = 0; i < total; i++) {
            SpatialPoint point = model.getPoint(i);
            double x = point.getX();
            double y = point.getY();
            if (x < minX || y < minY || x >= maxX || y >= maxY) {
                continue;
            }
            if (selected.get(i)) {
                selectedInView.add(i);
                continue;
            }
            long key = cellKey(x, y, cellSize);
            grid.putIfAbsent(key, i);
        }

        int stride = 1;
        if (grid.size() > maxPoints) {
            stride = (int) Math.ceil((double) grid.size() / maxPoints);
        }
        int step = 0;
        for (Integer index : grid.values()) {
            if ((step++ % stride) != 0) {
                continue;
            }
            SpatialPoint point = model.getPoint(index);
            g.setColor(colorForUnselected(point));
            ellipse.setFrame(point.getX() - radius, point.getY() - radius, diameter, diameter);
            g.fill(ellipse);
        }

        g.setColor(selectedColor);
        for (int index : selectedInView) {
            SpatialPoint point = model.getPoint(index);
            ellipse.setFrame(point.getX() - radius, point.getY() - radius, diameter, diameter);
            g.fill(ellipse);
        }

        g.dispose();
    }

    private void paintAllInView(Graphics2D g, Ellipse2D ellipse, BitSet selected, int total,
                                double minX, double minY, double maxX, double maxY,
                                double radius, double diameter) {
        for (int i = 0; i < total; i++) {
            SpatialPoint point = model.getPoint(i);
            double x = point.getX();
            double y = point.getY();
            if (x < minX || y < minY || x >= maxX || y >= maxY) {
                continue;
            }
            g.setColor(selected.get(i) ? selectedColor : colorForUnselected(point));
            ellipse.setFrame(x - radius, y - radius, diameter, diameter);
            g.fill(ellipse);
        }
    }

    private Color colorForUnselected(SpatialPoint point) {
        if (colorizeKey == null || colorByValue.isEmpty()) {
            return pointColor;
        }
        return colorByValue.getOrDefault(point.getAttribute(colorizeKey), pointColor);
    }

    private static int estimateMaxDrawPoints(double downsampleFactor) {
        double scaled = 12000.0 / Math.max(1.0, Math.sqrt(downsampleFactor));
        return (int) Math.max(500, Math.min(25000, scaled));
    }

    private static long cellKey(double x, double y, double cellSize) {
        long cx = (long) Math.floor(x / cellSize);
        long cy = (long) Math.floor(y / cellSize);
        return (cx << 32) ^ (cy & 0xffffffffL);
    }
}
