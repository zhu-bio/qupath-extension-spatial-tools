package qupath.ext.spatialtools;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A single spatial coordinate: geometry {@code (x, y)} plus uniform attribute columns.
 */
public class SpatialPoint {

    private double x;
    private double y;
    private final Map<String, String> attributes = new LinkedHashMap<>();

    public SpatialPoint(double x, double y) {
        this(x, y, Collections.emptyMap());
    }

    public SpatialPoint(double x, double y, Map<String, String> attributes) {
        this.x = x;
        this.y = y;
        if (attributes != null) {
            for (Map.Entry<String, String> entry : attributes.entrySet()) {
                if (entry.getKey() == null) {
                    continue;
                }
                this.attributes.put(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
            }
        }
    }

    public SpatialPoint copy() {
        return new SpatialPoint(x, y, attributes);
    }

    public double getX() {
        return x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return y;
    }

    public void setY(double y) {
        this.y = y;
    }

    public String getAttribute(String key) {
        if (key == null) {
            return "";
        }
        String value = attributes.get(key);
        return value == null ? "" : value;
    }

    public void setAttribute(String key, String value) {
        if (key == null) {
            return;
        }
        attributes.put(key, value == null ? "" : value);
    }

    public void removeAttribute(String key) {
        if (key != null) {
            attributes.remove(key);
        }
    }

    public Map<String, String> getAttributes() {
        return Collections.unmodifiableMap(attributes);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SpatialPoint other)) {
            return false;
        }
        return Double.compare(x, other.x) == 0
                && Double.compare(y, other.y) == 0
                && attributes.equals(other.attributes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(x, y, attributes);
    }
}
