package qupath.ext.spatialtools.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import qupath.ext.spatialtools.SpatialPoint;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvCoordinateIOTest {

    @TempDir
    Path tempDir;

    @Test
    void readKeepsAllNonGeometryColumnsVerbatim() throws Exception {
        Path csv = write("""
                id,x,y,group,sample,fov,seurat_barcode
                p1,100,200,A,s1,1,AAAC
                p2,150.5,250,B,,2,
                """);
        var doc = CsvCoordinateIO.read(csv);
        assertEquals(List.of("id", "group", "sample", "fov", "seurat_barcode"), doc.attributeKeys());
        assertEquals(2, doc.points().size());
        SpatialPoint p1 = doc.points().get(0);
        assertEquals(100.0, p1.getX());
        assertEquals(200.0, p1.getY());
        assertEquals("p1", p1.getAttribute("id"));
        assertEquals("A", p1.getAttribute("group"));
        SpatialPoint p2 = doc.points().get(1);
        assertEquals(150.5, p2.getX());
        assertEquals("", p2.getAttribute("sample"));
        assertEquals("", p2.getAttribute("seurat_barcode"));
    }

    @Test
    void writeDoesNotEmitOriginalsCommittedOrSidecar() throws Exception {
        Path csv = write("""
                id,x,y,group
                p1,1,2,A
                """);
        var doc = CsvCoordinateIO.read(csv);
        Path out = tempDir.resolve("out.csv");
        double[] bareX = doc.points().stream().mapToDouble(SpatialPoint::getX).toArray();
        double[] bareY = doc.points().stream().mapToDouble(SpatialPoint::getY).toArray();
        CsvCoordinateIO.write(out, doc.points(), doc.attributeKeys(), bareX, bareY);
        String text = Files.readString(out);
        assertTrue(text.startsWith("x,y,id,group"));
        assertFalse(text.contains("x_original"));
        assertFalse(text.contains("y_original"));
        assertFalse(text.contains("committed"));
        assertFalse(Files.exists(tempDir.resolve("out.meta.json")));
        assertFalse(Files.exists(tempDir.resolve("out.json")));
    }

    @Test
    void writeUsesFrozenBareNotLiveGeometry() throws Exception {
        Path csv = write("""
                x,y,id
                1,2,p1
                """);
        var doc = CsvCoordinateIO.read(csv);
        doc.points().get(0).setX(99);
        doc.points().get(0).setY(88);
        Path out = tempDir.resolve("frozen.csv");
        CsvCoordinateIO.write(out, doc.points(), doc.attributeKeys(), new double[]{1}, new double[]{2});
        var reread = CsvCoordinateIO.read(out);
        assertEquals(1.0, reread.points().get(0).getX());
        assertEquals(2.0, reread.points().get(0).getY());
    }

    @Test
    void xyAliasesAreGeometryNotAttributes() throws Exception {
        Path csv = write("""
                id,X,Y,group
                a,3,4,g
                """);
        var doc = CsvCoordinateIO.read(csv);
        assertEquals(List.of("id", "group"), doc.attributeKeys());
        assertEquals(3.0, doc.points().get(0).getX());
        assertEquals(4.0, doc.points().get(0).getY());
    }

    @Test
    void oldSessionColumnsBecomeAttributes() throws Exception {
        Path csv = write("""
                x,y,x_original,y_original,id,group,committed
                10,20,1,2,p1,r1,true
                """);
        var doc = CsvCoordinateIO.read(csv);
        assertEquals(List.of("x_original", "y_original", "id", "group", "committed"), doc.attributeKeys());
        assertEquals(10.0, doc.points().get(0).getX());
        assertEquals("true", doc.points().get(0).getAttribute("committed"));
        assertEquals("p1", doc.points().get(0).getAttribute("id"));
    }

    @Test
    void isReservedGeometry() {
        assertTrue(CsvCoordinateIO.isReservedGeometry("x"));
        assertTrue(CsvCoordinateIO.isReservedGeometry("Y"));
        assertFalse(CsvCoordinateIO.isReservedGeometry("id"));
        assertFalse(CsvCoordinateIO.isReservedGeometry("x_original"));
    }

    private Path write(String contents) throws Exception {
        Path csv = tempDir.resolve("points.csv");
        Files.writeString(csv, contents);
        return csv;
    }
}
