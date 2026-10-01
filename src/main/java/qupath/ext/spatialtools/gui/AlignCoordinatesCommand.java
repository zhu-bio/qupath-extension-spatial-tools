package qupath.ext.spatialtools.gui;

import javafx.application.Platform;
import javafx.stage.WindowEvent;
import qupath.ext.spatialtools.PointDisplayPrefs;
import qupath.ext.spatialtools.io.CoordPairColumns;
import qupath.ext.spatialtools.io.CsvCoordinateIO;
import qupath.lib.gui.QuPathGUI;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Opens Spatial Tools (docked analysis tab by default) and owns the single shared document.
 */
public class AlignCoordinatesCommand implements Runnable {

    private static final Map<QuPathGUI, AlignCoordinatesCommand> INSTANCES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private final QuPathGUI qupath;
    private AlignCoordinatesPane pane;
    private boolean quitFilterInstalled;

    private AlignCoordinatesCommand(QuPathGUI qupath) {
        this.qupath = qupath;
        installQuitFilter();
    }

    /** Shared command / document controller for this QuPath GUI. */
    public static AlignCoordinatesCommand get(QuPathGUI qupath) {
        return INSTANCES.computeIfAbsent(qupath, AlignCoordinatesCommand::new);
    }

    public AlignCoordinatesPane getPane() {
        return pane;
    }

    @Override
    public void run() {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(this);
            return;
        }
        ensurePaneShowing();
    }

    /**
     * Ensure the Spatial Tools tab is open (docked by default; undock via tab context menu).
     */
    public AlignCoordinatesPane ensurePaneShowing() {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("ensurePaneShowing must run on the JavaFX thread");
        }
        installQuitFilter();
        if (pane != null && pane.isShowing()) {
            pane.toFront();
            return pane;
        }
        pane = new AlignCoordinatesPane(qupath);
        pane.show();
        return pane;
    }

    private void installQuitFilter() {
        if (quitFilterInstalled) {
            return;
        }
        var stage = qupath.getStage();
        if (stage == null) {
            return;
        }
        stage.addEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, this::onQuPathCloseRequest);
        quitFilterInstalled = true;
    }

    private void onQuPathCloseRequest(WindowEvent event) {
        if (pane != null) {
            pane.handleQuPathCloseRequest(event);
        }
    }

    /**
     * Replace the single attached document with a CSV (verbatim; no scale).
     * Active tag keys and XY source come from Java prefs for this header fingerprint
     * when available; otherwise tags default to non-{@code committed} columns and XY
     * to the sole/first suffix pair when present (bare-only CSVs need Clone position… in the UI).
     */
    public void loadCsv(Path csvPath) throws IOException {
        loadCsv(csvPath, null);
    }

    /**
     * Replace the single attached document with a CSV. Optional {@code activeTagKeys}
     * selects the search/tag subset; unknown names are ignored.
     */
    public void loadCsv(Path csvPath, Collection<String> activeTagKeys) throws IOException {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("loadCsv must run on the JavaFX thread");
        }
        CsvCoordinateIO.CsvDocument doc = CsvCoordinateIO.read(csvPath);
        Collection<String> active = activeTagKeys;
        if (active == null) {
            active = PointDisplayPrefs.loadActiveTagKeys(doc.attributeKeys())
                    .orElseGet(() -> PointDisplayPrefs.suggestedActiveTagKeys(doc.attributeKeys()));
        }
        var suffixes = CoordPairColumns.suffixPairs(doc.attributeKeys());
        String xySuffix = PointDisplayPrefs.loadXySuffix(doc.attributeKeys())
                .filter(s -> s != null && !s.isBlank())
                .filter(s -> CoordPairColumns.resolve(s, suffixes).isPresent())
                .orElse(null);
        if (xySuffix == null && !suffixes.isEmpty()) {
            xySuffix = suffixes.get(0).suffix();
        }
        AlignCoordinatesPane p = ensurePaneShowing();
        p.loadDocument(doc, csvPath, active, xySuffix);
    }
}
