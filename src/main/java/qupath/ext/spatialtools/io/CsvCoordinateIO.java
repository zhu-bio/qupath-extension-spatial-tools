package qupath.ext.spatialtools.io;

import qupath.ext.spatialtools.SpatialPoint;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CSV import/export for spatial coordinates. Bare {@code x}/{@code y} (aliases
 * {@code X}/{@code Y}) are required on read and written from frozen originals;
 * every other column is kept as an attribute (including optional {@code x_*}/{@code y_*} pairs).
 */
public final class CsvCoordinateIO {

    private CsvCoordinateIO() {
    }

    public record CsvDocument(List<SpatialPoint> points, List<String> attributeKeys) {
        public CsvDocument {
            points = List.copyOf(points);
            attributeKeys = List.copyOf(attributeKeys);
        }
    }

    public static boolean isReservedGeometry(String header) {
        if (header == null) {
            return false;
        }
        String n = header.trim().toLowerCase(Locale.ROOT);
        return "x".equals(n) || "y".equals(n);
    }

    public static CsvDocument read(Path path) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String headerLine = reader.readLine();
            if (headerLine == null || headerLine.isBlank()) {
                throw new IOException("CSV file is empty: " + path);
            }
            if (headerLine.startsWith("\uFEFF")) {
                headerLine = headerLine.substring(1);
            }

            List<String> headers = parseCsvLine(headerLine);
            int xIndex = -1;
            int yIndex = -1;
            List<Integer> attributeIndices = new ArrayList<>();
            LinkedHashSet<String> attributeKeys = new LinkedHashSet<>();
            for (int i = 0; i < headers.size(); i++) {
                String header = headers.get(i) == null ? "" : headers.get(i);
                String normalized = header.trim().toLowerCase(Locale.ROOT);
                if (xIndex < 0 && "x".equals(normalized)) {
                    xIndex = i;
                    continue;
                }
                if (yIndex < 0 && "y".equals(normalized)) {
                    yIndex = i;
                    continue;
                }
                if (attributeKeys.add(header)) {
                    attributeIndices.add(i);
                }
            }
            if (xIndex < 0 || yIndex < 0) {
                throw new IOException("CSV must contain x and y columns (aliases X/Y accepted): " + path);
            }

            List<String> keyList = new ArrayList<>(attributeKeys);
            List<SpatialPoint> points = new ArrayList<>();
            String line;
            int rowNumber = 1;
            while ((line = reader.readLine()) != null) {
                rowNumber++;
                if (line.isBlank()) {
                    continue;
                }
                List<String> values = parseCsvLine(line);
                if (values.size() <= Math.max(xIndex, yIndex)) {
                    throw new IOException("Row " + rowNumber + " is missing x/y values");
                }
                double x = parseDouble(values.get(xIndex), "x", rowNumber);
                double y = parseDouble(values.get(yIndex), "y", rowNumber);
                Map<String, String> attrs = new LinkedHashMap<>();
                for (int i = 0; i < attributeIndices.size(); i++) {
                    int colIndex = attributeIndices.get(i);
                    String value = colIndex < values.size() && values.get(colIndex) != null
                            ? values.get(colIndex)
                            : "";
                    attrs.put(keyList.get(i), value);
                }
                points.add(new SpatialPoint(x, y, attrs));
            }
            return new CsvDocument(points, keyList);
        }
    }

    /**
     * Write CSV with frozen bare {@code x}/{@code y} (never live overlay geometry).
     * Callers must sync live coordinates into the current writable pair attributes first.
     */
    public static void write(Path path, List<SpatialPoint> points, List<String> attributeKeys,
                             double[] frozenBareX, double[] frozenBareY) throws IOException {
        List<SpatialPoint> pts = points == null ? List.of() : points;
        List<String> keys = attributeKeys == null ? List.of() : List.copyOf(attributeKeys);
        if (frozenBareX == null || frozenBareY == null
                || frozenBareX.length != pts.size() || frozenBareY.length != pts.size()) {
            throw new IllegalArgumentException(
                    "Frozen bare x/y length must match point count (" + pts.size() + ").");
        }
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            writer.write("x,y");
            for (String header : keys) {
                writer.write(',');
                writer.write(escapeCsv(header));
            }
            writer.newLine();

            for (int i = 0; i < pts.size(); i++) {
                SpatialPoint point = pts.get(i);
                writer.write(CoordPairColumns.formatCoord(frozenBareX[i]));
                writer.write(',');
                writer.write(CoordPairColumns.formatCoord(frozenBareY[i]));
                for (String header : keys) {
                    writer.write(',');
                    writer.write(escapeCsv(point.getAttribute(header)));
                }
                writer.newLine();
            }
        }
    }

    private static double parseDouble(String value, String column, int rowNumber) throws IOException {
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            throw new IOException("Invalid " + column + " at row " + rowNumber + ": " + value, e);
        }
    }

    static List<String> parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString());
        return fields;
    }

    public static String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
