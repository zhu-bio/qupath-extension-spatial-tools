package qupath.ext.spatialtools.gui;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.event.EventHandler;
import javafx.event.ActionEvent;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.util.converter.DefaultStringConverter;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import org.controlsfx.glyphfont.FontAwesome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qupath.ext.spatialtools.ImagePixelSize;
import qupath.ext.spatialtools.LoadPixelSizeInfo;
import qupath.ext.spatialtools.PointDisplayPrefs;
import qupath.ext.spatialtools.SearchMode;
import qupath.ext.spatialtools.SpatialCoordinateModel;
import qupath.ext.spatialtools.SpatialPoint;
import qupath.ext.spatialtools.SpatialTagAssigner;
import qupath.ext.spatialtools.TagValueColormap;
import qupath.ext.spatialtools.io.CoordPairColumns;
import qupath.ext.spatialtools.io.CsvCoordinateIO;
import qupath.fx.dialogs.Dialogs;
import qupath.fx.dialogs.FileChoosers;
import qupath.fx.utils.FXUtils;
import qupath.lib.color.ColorToolsAwt;
import qupath.lib.gui.commands.InteractiveObjectImporter;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.gui.tools.IconFactory;
import qupath.lib.gui.tools.IconFactory.PathIcons;
import qupath.lib.gui.viewer.QuPathViewer;
import qupath.lib.objects.PathObject;
import qupath.lib.objects.classes.PathClass;
import qupath.lib.objects.hierarchy.PathObjectHierarchy;
import qupath.lib.objects.hierarchy.events.PathObjectHierarchyListener;
import qupath.lib.roi.interfaces.ROI;

import java.awt.Desktop;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Spatial Tools UI — default docked in QuPath's analysis tab pane (undockable).
 */
public class AlignCoordinatesPane {

    private static final Logger logger = LoggerFactory.getLogger(AlignCoordinatesPane.class);
    /** User-facing product name for dialogs and notifications. */
    private static final String UI_NAME = "Spatial Tools";
    private static final String TAB_ID = "qupath.ext.spatialtools.align";

    private final QuPathGUI qupath;
    private final SpatialCoordinateModel model = new SpatialCoordinateModel();
    private final CoordinateOverlay overlay;
    private final TransformMouseListener mouseListener = new TransformMouseListener();
    private final EventHandler<KeyEvent> keyboardNudgeHandler = this::handleKeyboardNudge;

    private BorderPane root;
    private Tab tab;
    private Label pathLabel;
    private Label statusLabel;
    private TextField translateStepField;
    private TextField rotateStepField;
    private CheckBox keyboardCheck;
    private ToggleButton panToggle;
    private Button saveButton;
    private Button saveAsButton;
    private Button closeButton;
    private Button undoButton;
    private Button redoButton;
    private Button infoButton;
    private Button colormapButton;
    private TableView<TagRow> tagTable;
    private boolean refreshingTagTable;
    /** Active colorize key, or null when off (session-only; not persisted). */
    private String colorizeKey;
    private Stage colorizeLegendStage;
    private GridPane colorizeLegendGrid;
    private Stage nonClosedBrowserStage;
    private Label nonClosedBrowserCountLabel;
    private Label nonClosedBrowserPositionLabel;
    private Label nonClosedBrowserNameLabel;
    private Button nonClosedBrowserFirstButton;
    private Button nonClosedBrowserPrevButton;
    private Button nonClosedBrowserNextButton;
    private Button nonClosedBrowserLastButton;
    private UUID nonClosedBrowserCurrentId;
    private int nonClosedBrowserCurrentIndex;
    private PathObjectHierarchy nonClosedBrowserHierarchy;
    private PathObjectHierarchyListener nonClosedBrowserHierarchyListener;

    public AlignCoordinatesPane(QuPathGUI qupath) {
        this.qupath = qupath;
        var viewer = qupath.getViewer();
        overlay = new CoordinateOverlay(viewer.getOverlayOptions());
        overlay.setModel(model);
    }

    public SpatialCoordinateModel getModel() {
        return model;
    }

    public CoordinateOverlay getOverlay() {
        return overlay;
    }

    /**
     * Show Spatial Tools docked in the analysis tab pane (default). Right-click tab → Undock for a floating window;
     * closing the floating window redocks it.
     */
    public void show() {
        if (root == null) {
            root = buildContent();
            root.setMaxWidth(Double.MAX_VALUE);
            root.setMaxHeight(Double.MAX_VALUE);
        }
        ensureTabDockedOrFocus();
        if (!model.isEmpty()) {
            attachOverlayExclusive();
        }
        updateStatus();
    }

    private void ensureTabDockedOrFocus() {
        qupath.showAnalysisPaneProperty().set(true);
        TabPane analysisTabs = qupath.getAnalysisTabPane();
        if (analysisTabs == null) {
            logger.warn("Analysis tab pane unavailable; Spatial Tools cannot dock");
            return;
        }

        if (tab == null) {
            tab = new Tab("Spatial");
            tab.setId(TAB_ID);
            tab.setContent(root);
            tab.setClosable(true);
            tab.setOnCloseRequest(e -> {
                if (!confirmDiscardIfDirty()) {
                    e.consume();
                    return;
                }
                cleanup();
                tab = null;
                root = null;
            });
            FXUtils.makeTabUndockable(tab);
        }

        if (tab.getTabPane() == null && root.getScene() != null && root.getScene().getWindow() != null) {
            Window w = root.getScene().getWindow();
            if (w instanceof Stage s) {
                s.toFront();
            }
            w.requestFocus();
            return;
        }

        if (tab.getContent() == null) {
            tab.setContent(root);
        }
        if (!analysisTabs.getTabs().contains(tab)) {
            analysisTabs.getTabs().add(tab);
        }
        analysisTabs.getSelectionModel().select(tab);
    }

    public void loadDocument(CsvCoordinateIO.CsvDocument doc, Path path, Collection<String> activeTagKeys) {
        loadDocument(doc, path, activeTagKeys, null);
    }

    /**
     * @param xySuffix non-blank suffix to apply as live source; {@code null}/blank leaves bare
     *                 (Save blocked until Clone position…)
     */
    public void loadDocument(CsvCoordinateIO.CsvDocument doc, Path path, Collection<String> activeTagKeys,
                             String xySuffix) {
        clearColorize();
        model.replaceDocument(doc, path, activeTagKeys);
        if (xySuffix != null && !xySuffix.isBlank()) {
            try {
                model.applyXySource(xySuffix);
            } catch (IllegalArgumentException ex) {
                logger.warn("Could not apply XY source '{}': {}", xySuffix, ex.getMessage());
            }
        }
        if (path != null) {
            PointDisplayPrefs.saveLastCsvPath(path.toAbsolutePath().toString());
        }
        attachOverlayExclusive();
        updateStatus();
        repaintViewer();
        hintIfOutsideImage();
    }

    /** Keep only this pane's overlay on the viewer (single-document model). */
    private void attachOverlayExclusive() {
        QuPathViewer viewer = qupath.getViewer();
        if (viewer == null) {
            return;
        }
        var layers = viewer.getCustomOverlayLayers();
        layers.removeIf(layer -> layer instanceof CoordinateOverlay && layer != overlay);
        if (!layers.contains(overlay)) {
            layers.add(overlay);
        }
    }

    public boolean isShowing() {
        if (tab == null || root == null) {
            return false;
        }
        if (tab.getTabPane() != null) {
            return true;
        }
        return root.getScene() != null
                && root.getScene().getWindow() != null
                && root.getScene().getWindow().isShowing();
    }

    /**
     * QuPath main-window close. Consume the event to abort quit when the user
     * cancels or Save / Save As does not complete.
     */
    public void handleQuPathCloseRequest(WindowEvent event) {
        if (!isShowing() || !model.isDirty()) {
            return;
        }
        switch (promptUnsavedOnQuit()) {
            case SAVE -> {
                if (!saveForQuit()) {
                    event.consume();
                }
            }
            case SAVE_AS -> {
                if (!saveCsvAs()) {
                    event.consume();
                }
            }
            case CANCEL -> event.consume();
            case DISCARD -> {
                // let QuPath continue quitting
            }
        }
    }

    public void toFront() {
        ensureTabDockedOrFocus();
    }

    private Window getOwnerWindow() {
        if (root != null && root.getScene() != null && root.getScene().getWindow() != null) {
            return root.getScene().getWindow();
        }
        return qupath.getStage();
    }

    private Stage getOwnerStage() {
        Window w = getOwnerWindow();
        return w instanceof Stage s ? s : qupath.getStage();
    }

    private BorderPane buildContent() {
        pathLabel = new Label("(no file)");
        pathLabel.setWrapText(false);
        pathLabel.setTextOverrun(OverrunStyle.LEADING_ELLIPSIS);
        pathLabel.setMinWidth(0);
        pathLabel.setMaxWidth(Double.MAX_VALUE);
        pathLabel.setStyle("-fx-text-fill: #555;");
        pathLabel.setPadding(new Insets(4, 8, 0, 8));
        pathLabel.setOnMouseEntered(e -> {
            if (canRevealCsv()) {
                pathLabel.setUnderline(true);
                pathLabel.setCursor(Cursor.HAND);
            }
        });
        pathLabel.setOnMouseExited(e -> {
            pathLabel.setUnderline(false);
            pathLabel.setCursor(Cursor.DEFAULT);
        });
        pathLabel.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && canRevealCsv()) {
                revealCsvInFileManager();
            }
        });

        statusLabel = new Label("Open a CSV of spatial coordinates to begin.");
        statusLabel.setWrapText(false);
        statusLabel.setStyle("-fx-text-fill: #555;");
        statusLabel.setPadding(new Insets(4, 8, 4, 8));
        statusLabel.setMaxWidth(Double.MAX_VALUE);

        VBox statusBar = new VBox(pathLabel, statusLabel);
        statusBar.setMinWidth(0);
        statusBar.setMaxWidth(Double.MAX_VALUE);

        translateStepField = compactStepField(formatStep(PointDisplayPrefs.loadTranslateStep()));
        rotateStepField = compactStepField(formatStep(PointDisplayPrefs.loadRotateStep()));
        bindStepPersistence(translateStepField, PointDisplayPrefs::saveTranslateStep);
        bindStepPersistence(rotateStepField, PointDisplayPrefs::saveRotateStep);

        Button openButton = iconButton(
                IconFactory.createNode(FontAwesome.Glyph.FOLDER_OPEN),
                "Open CSV…",
                e -> openCsv());

        saveButton = iconButton(
                IconFactory.createNode(FontAwesome.Glyph.SAVE),
                "Save CSV",
                e -> saveCsv());
        saveAsButton = iconButton(
                saveAsGraphic(),
                "Save As…",
                e -> saveCsvAs());
        closeButton = iconButton(
                IconFactory.createNode(FontAwesome.Glyph.TIMES_CIRCLE),
                "Close CSV",
                e -> closeCsv());

        panToggle = new ToggleButton();
        panToggle.getStyleClass().add("align-pan-toggle");
        panToggle.setGraphic(IconFactory.createNode(16, 16, PathIcons.MOVE_TOOL));
        panToggle.setTooltip(new Tooltip(
                "Pan: drag to translate selected points (or all if none selected); Shift+drag to rotate."));
        panToggle.selectedProperty().addListener((obs, oldVal, enabled) -> setTransformMode(enabled));

        undoButton = iconButton(
                IconFactory.createNode(16, 16, PathIcons.UNDO),
                "Undo",
                e -> {
                    if (!model.undo()) {
                        Dialogs.showWarningNotification(UI_NAME, "Nothing to undo.");
                        return;
                    }
                    updateStatus();
                    repaintViewer();
                });
        redoButton = iconButton(
                IconFactory.createNode(FontAwesome.Glyph.REPEAT),
                "Redo",
                e -> {
                    if (!model.redo()) {
                        Dialogs.showWarningNotification(UI_NAME, "Nothing to redo.");
                        return;
                    }
                    updateStatus();
                    repaintViewer();
                });

        infoButton = iconButton(
                IconFactory.createNode(16, 16, PathIcons.INFO),
                "Document info…",
                e -> showDocumentInfoDialog());

        colormapButton = iconButton(
                IconFactory.createNode(FontAwesome.Glyph.PAINT_BRUSH),
                "Colormap legend",
                e -> toggleColorizeLegend());
        colormapButton.setVisible(false);
        colormapButton.setManaged(false);

        MenuButton menuButton = new MenuButton("☰");
        menuButton.setTooltip(new Tooltip("Menu"));
        MenuItem pointSettingsItem = new MenuItem("Settings…");
        pointSettingsItem.setOnAction(e -> showPointSettingsDialog());
        MenuItem scaleItem = new MenuItem("Scale…");
        scaleItem.setOnAction(e -> showScaleDialog());
        MenuItem centerItem = new MenuItem("Center…");
        centerItem.setOnAction(e -> showCenterDialog());
        MenuItem rotate180Item = new MenuItem("Rotate points 180°");
        rotate180Item.setOnAction(e -> rotateAllPoints180());
        MenuItem reselectTagsItem = new MenuItem("Reselect tag columns…");
        reselectTagsItem.setOnAction(e -> reselectTagColumns());
        MenuItem reselectXyItem = new MenuItem("Reselect XY source…");
        reselectXyItem.setOnAction(e -> reselectXySource());
        MenuItem clonePositionItem = new MenuItem("Clone position…");
        clonePositionItem.setOnAction(e -> clonePosition());
        MenuItem importObjectsItem = new MenuItem("Import objects…");
        importObjectsItem.setOnAction(e -> importObjectsFromFile());
        MenuItem autoAssignItem = new MenuItem("Assign Tags from Annotations…");
        autoAssignItem.setOnAction(e -> showAutoAssignDialog());
        MenuItem nonClosedBrowserItem = new MenuItem("Browse Non-Closed Annotations…");
        nonClosedBrowserItem.setOnAction(e -> showNonClosedAnnotationsBrowser());
        menuButton.getItems().addAll(
                pointSettingsItem, scaleItem, centerItem, rotate180Item,
                reselectTagsItem, reselectXyItem, clonePositionItem, importObjectsItem,
                autoAssignItem, nonClosedBrowserItem);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        ToolBar toolbar = new ToolBar(
                openButton, saveButton, saveAsButton, closeButton, panToggle, undoButton, redoButton,
                spacer, colormapButton, infoButton, menuButton);
        updateToolbarActionsEnabled();

        keyboardCheck = new CheckBox("Keyboard");
        keyboardCheck.setMinWidth(Region.USE_PREF_SIZE);
        keyboardCheck.setTooltip(new Tooltip(
                "When checked, WASD translates and Q/E rotates using the step fields (overrides QuPath tool shortcuts)."));
        keyboardCheck.selectedProperty().addListener((obs, oldVal, enabled) -> setKeyboardMode(enabled));

        VBox body = new VBox(8,
                buttonRow(
                        iconButton(
                                IconFactory.createNode(FontAwesome.Glyph.SEARCH),
                                "Search tags…",
                                e -> showSearchDialog()),
                        iconButton(
                                IconFactory.createNode(16, 16, PathIcons.SELECTION_MODE),
                                "Select points inside the selected annotation ROI", e -> selectInRoi()),
                        iconButton(
                                IconFactory.createNode(FontAwesome.Glyph.CHECK),
                                "Select all points, including points outside the image view", e -> {
                            model.selectAllPoints();
                            updateStatus();
                            repaintViewer();
                        }),
                        iconButton(
                                IconFactory.createNode(FontAwesome.Glyph.TIMES),
                                "Clear the current point selection", e -> {
                            model.clearSelection();
                            updateStatus();
                            repaintViewer();
                        }),
                        iconButton(
                                IconFactory.createNode(FontAwesome.Glyph.MINUS),
                                "Delete selected points", e -> deleteSelection())
                ),
                buildTransformControls(),
                buildTagPanel()
        );

        ScrollPane bodyScroll = new ScrollPane(body);
        bodyScroll.setFitToWidth(true);
        bodyScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

        BorderPane pane = new BorderPane();
        pane.setTop(toolbar);
        pane.setCenter(bodyScroll);
        pane.setBottom(statusBar);
        BorderPane.setMargin(bodyScroll, new Insets(8, 12, 8, 12));
        BorderPane.setMargin(toolbar, new Insets(4, 4, 0, 4));
        var css = AlignCoordinatesPane.class.getResource("/qupath/ext/spatialtools/css/align.css");
        if (css != null) {
            pane.getStylesheets().add(css.toExternalForm());
        }
        return pane;
    }

    private static Button iconButton(javafx.scene.Node graphic, String tooltip,
                                     javafx.event.EventHandler<javafx.event.ActionEvent> action) {
        Button button = new Button();
        button.setGraphic(graphic);
        button.setTooltip(new Tooltip(tooltip));
        button.setOnAction(action);
        return button;
    }

    private static Button iconKeyButton(javafx.scene.Node graphic, String keyLabel, String tooltip,
                                        javafx.event.EventHandler<javafx.event.ActionEvent> action) {
        Button button = new Button(keyLabel);
        button.setGraphic(graphic);
        button.setContentDisplay(ContentDisplay.LEFT);
        button.setGraphicTextGap(4);
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setMinHeight(Region.USE_PREF_SIZE);
        button.setTooltip(new Tooltip(tooltip));
        button.setOnAction(action);
        return button;
    }

    private static TextField compactStepField(String initial) {
        TextField field = new TextField(initial);
        field.setAlignment(Pos.CENTER);
        return field;
    }

    private static String formatStep(double value) {
        if (Double.isFinite(value) && value == Math.rint(value) && Math.abs(value) < 1e12) {
            return Long.toString(Math.round(value));
        }
        return Double.toString(value);
    }

    private static void bindStepPersistence(TextField field, java.util.function.DoubleConsumer save) {
        field.focusedProperty().addListener((obs, wasFocused, focused) -> {
            if (!focused) {
                persistStepField(field, save);
            }
        });
        field.setOnAction(e -> persistStepField(field, save));
    }

    private static void persistStepField(TextField field, java.util.function.DoubleConsumer save) {
        try {
            save.accept(parsePositiveField(field, "step"));
        } catch (IllegalArgumentException ignored) {
            // Keep the typed text; only persist valid positive steps.
        }
    }

    private GridPane buildTransformControls() {
        GridPane pad = new GridPane();
        pad.setHgap(4);
        pad.setVgap(4);
        pad.setAlignment(Pos.CENTER_LEFT);

        Button up = iconKeyButton(
                IconFactory.createNode(FontAwesome.Glyph.ARROW_UP),
                "w",
                "Translate up by step (w)",
                e -> applyTranslate(0, -1));
        Button left = iconKeyButton(
                IconFactory.createNode(FontAwesome.Glyph.ARROW_LEFT),
                "a",
                "Translate left by step (a)",
                e -> applyTranslate(-1, 0));
        Button right = iconKeyButton(
                IconFactory.createNode(FontAwesome.Glyph.ARROW_RIGHT),
                "d",
                "Translate right by step (d)",
                e -> applyTranslate(1, 0));
        Button down = iconKeyButton(
                IconFactory.createNode(FontAwesome.Glyph.ARROW_DOWN),
                "s",
                "Translate down by step (s)",
                e -> applyTranslate(0, 1));

        // Image Y is down, so the model’s math-positive angle appears clockwise on screen.
        Button ccw = iconKeyButton(
                IconFactory.createNode(FontAwesome.Glyph.ROTATE_LEFT),
                "q",
                "Rotate counter-clockwise by step (q)",
                e -> applyRotate(-1));
        Button cw = iconKeyButton(
                IconFactory.createNode(FontAwesome.Glyph.ROTATE_RIGHT),
                "e",
                "Rotate clockwise by step (e)",
                e -> applyRotate(1));
        Button mirror = iconButton(
                IconFactory.createNode(FontAwesome.Glyph.ARROWS_H),
                "Mirror selected points left-right",
                e -> mirrorSelectedLeftRight());

        translateStepField.setTooltip(new Tooltip("Positive translate step (image units)"));
        translateStepField.prefWidthProperty().bind(up.widthProperty());
        translateStepField.minWidthProperty().bind(up.widthProperty());
        translateStepField.maxWidthProperty().bind(up.widthProperty());

        rotateStepField.setTooltip(new Tooltip("Positive rotate step (degrees)"));
        rotateStepField.setPrefColumnCount(2);
        rotateStepField.setPrefWidth(40);
        rotateStepField.setMinWidth(40);
        rotateStepField.setMaxWidth(40);

        Region gap = new Region();
        gap.setMinWidth(8);
        gap.setPrefWidth(8);

        // Row 0:              w              mirror
        // Row 1: a  step  d | q  °  e
        // Row 2:      s     | Keyboard
        pad.add(up, 1, 0);
        pad.add(left, 0, 1);
        pad.add(translateStepField, 1, 1);
        pad.add(right, 2, 1);
        pad.add(down, 1, 2);

        pad.add(gap, 3, 1);
        pad.add(mirror, 5, 0);
        pad.add(ccw, 4, 1);
        pad.add(rotateStepField, 5, 1);
        pad.add(cw, 6, 1);
        pad.add(keyboardCheck, 4, 2, 3, 1);
        GridPane.setHalignment(keyboardCheck, HPos.LEFT);
        GridPane.setValignment(keyboardCheck, VPos.CENTER);
        return pad;
    }

    /** Same 16×16 footprint as other toolbar icons: floppy + corner plus. */
    private static javafx.scene.Node saveAsGraphic() {
        var disk = IconFactory.createNode(FontAwesome.Glyph.SAVE);
        var plus = IconFactory.createNode(FontAwesome.Glyph.PLUS);
        plus.setStyle("-fx-text-fill: #3a7bd5;");
        plus.setScaleX(0.7);
        plus.setScaleY(0.7);
        var badge = new Group(plus);
        var stack = new StackPane(disk, badge);
        stack.setMinSize(16, 16);
        stack.setPrefSize(16, 16);
        stack.setMaxSize(16, 16);
        stack.setClip(new javafx.scene.shape.Rectangle(16, 16));
        StackPane.setAlignment(badge, Pos.BOTTOM_RIGHT);
        return stack;
    }

    private static Button shortButton(String text, javafx.scene.Node graphic, String tooltip,
                                      javafx.event.EventHandler<javafx.event.ActionEvent> action) {
        Button button = new Button(text);
        button.setGraphic(graphic);
        button.setTooltip(new Tooltip(tooltip));
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(action);
        HBox.setHgrow(button, Priority.ALWAYS);
        return button;
    }

    private void updateToolbarActionsEnabled() {
        boolean hasData = !model.isEmpty();
        if (saveButton != null) {
            saveButton.setDisable(!hasData || !model.hasCurrentPath());
        }
        if (saveAsButton != null) {
            saveAsButton.setDisable(!hasData);
        }
        if (undoButton != null) {
            undoButton.setDisable(!model.canUndo());
        }
        if (redoButton != null) {
            redoButton.setDisable(!model.canRedo());
        }
        if (infoButton != null) {
            infoButton.setDisable(!hasData);
        }
        if (closeButton != null) {
            closeButton.setDisable(!hasData);
        }
    }

    private static HBox buttonRow(javafx.scene.Node... nodes) {
        HBox row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getChildren().addAll(nodes);
        return row;
    }

    private TitledPane buildTagPanel() {
        tagTable = new TableView<>();
        tagTable.setPlaceholder(new Label("No selection"));
        tagTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        tagTable.setPrefHeight(140);
        tagTable.setEditable(true);
        tagTable.setTooltip(new Tooltip("Active tags for the current point selection."));

        TableColumn<TagRow, String> keyCol = new TableColumn<>("Key");
        keyCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().key()));
        keyCol.setEditable(false);
        keyCol.setMinWidth(80);

        TableColumn<TagRow, String> valueCol = new TableColumn<>("Value");
        valueCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().display()));
        valueCol.setCellFactory(col -> new TextFieldTableCell<>(new DefaultStringConverter()) {
            @Override
            public void startEdit() {
                if (model.getSelectedCount() == 0) {
                    return;
                }
                super.startEdit();
                TagRow row = getTableRow() == null ? null : getTableRow().getItem();
                if (row != null && row.conflict() && getGraphic() instanceof TextField field) {
                    field.setText("");
                }
            }
        });
        valueCol.setOnEditCommit(event -> commitTagValue(event.getRowValue(), event.getNewValue()));

        TableColumn<TagRow, Void> colorizeCol = new TableColumn<>("");
        colorizeCol.setMinWidth(78);
        colorizeCol.setPrefWidth(82);
        colorizeCol.setMaxWidth(100);
        colorizeCol.setSortable(false);
        colorizeCol.setEditable(false);
        colorizeCol.setCellFactory(col -> new TableCell<>() {
            private final Button button = new Button();

            {
                button.setMaxWidth(Double.MAX_VALUE);
                button.setOnAction(e -> {
                    TagRow row = getTableRow() == null ? null : getTableRow().getItem();
                    if (row != null) {
                        toggleColorizeKey(row.key());
                    }
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    return;
                }
                TagRow row = getTableRow().getItem();
                boolean active = Objects.equals(row.key(), colorizeKey);
                button.setText(active ? "Decolor" : "Colorize");
                button.setDisable(model.isEmpty());
                setGraphic(button);
            }
        });

        tagTable.getColumns().add(keyCol);
        tagTable.getColumns().add(valueCol);
        tagTable.getColumns().add(colorizeCol);

        Button addKey = shortButton("Add key", IconFactory.createNode(FontAwesome.Glyph.PLUS),
                "Add an attribute column (empty on all points; becomes an active tag)", e -> addTagKey());
        Button deleteKey = shortButton("Delete key", IconFactory.createNode(FontAwesome.Glyph.TRASH),
                "Remove the selected key from all points (data gone on next Save)", e -> deleteTagKey());
        Button clearValue = shortButton("Clear", IconFactory.createNode(FontAwesome.Glyph.ERASER),
                "Clear the value on the current selection", e -> clearTagValue());
        Button auto = shortButton("Assign Tags from Annotations…", null,
                "Write PathClass or annotation name into a key for points inside annotations",
                e -> showAutoAssignDialog());

        VBox content = new VBox(6,
                tagTable,
                buttonRow(addKey, deleteKey, clearValue),
                buttonRow(auto));
        TitledPane pane = new TitledPane("Tags", content);
        pane.setExpanded(true);
        pane.setCollapsible(true);
        return pane;
    }

    private void refreshTagTable() {
        if (tagTable == null) {
            return;
        }
        refreshingTagTable = true;
        try {
            tagTable.getItems().clear();
            if (model.isEmpty()) {
                tagTable.setPlaceholder(new Label("Open a CSV to edit tags"));
                tagTable.setDisable(true);
                return;
            }
            tagTable.setDisable(false);
            if (model.getSelectedCount() == 0) {
                tagTable.setPlaceholder(new Label("No selection"));
            } else if (model.getActiveTagKeys().isEmpty()) {
                tagTable.setPlaceholder(new Label("No active tags — use Reselect tag columns…"));
            }
            for (String key : model.getActiveTagKeys()) {
                var view = model.getSelectionTagValue(key);
                tagTable.getItems().add(new TagRow(key, view.display(), view.conflict()));
            }
        } finally {
            refreshingTagTable = false;
        }
    }

    private void commitTagValue(TagRow row, String newValue) {
        if (refreshingTagTable || row == null) {
            return;
        }
        if (model.getSelectedCount() == 0) {
            refreshTagTable();
            return;
        }
        String value = newValue == null ? "" : newValue;
        if (row.conflict() && (value.isEmpty()
                || value.equals(SpatialCoordinateModel.SelectionTagValue.CONFLICT_PLACEHOLDER))) {
            refreshTagTable();
            return;
        }
        if (!row.conflict() && value.equals(row.display())) {
            return;
        }
        model.applyEdit(() -> model.setTagOnSelection(row.key(), value));
        updateStatus();
    }

    private void addTagKey() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Add key");
        dialog.setHeaderText("New attribute column (empty on all points; becomes an active tag).");
        dialog.setContentText("Key");
        dialog.initOwner(getOwnerWindow());
        var result = dialog.showAndWait();
        if (result.isEmpty()) {
            return;
        }
        try {
            String key = SpatialCoordinateModel.normalizeNewKey(result.get());
            model.applyEdit(() -> model.addAttributeKey(key, true));
            writeActiveTagPrefs();
            updateStatus();
        } catch (IllegalArgumentException ex) {
            Dialogs.showErrorMessage("Add key", ex.getMessage());
        }
    }

    private void deleteTagKey() {
        if (model.isEmpty()) {
            return;
        }
        TagRow row = tagTable == null ? null : tagTable.getSelectionModel().getSelectedItem();
        if (row == null) {
            Dialogs.showWarningNotification(UI_NAME, "Select a tag key in the table to delete.");
            return;
        }
        boolean ok = Dialogs.showYesNoDialog("Delete key",
                "Remove '" + row.key() + "' from all points? Data is gone on the next Save. This can be undone.");
        if (!ok) {
            return;
        }
        if (CoordPairColumns.isCoordPairColumn(row.key(), model.getXyPairs())) {
            Dialogs.showErrorMessage("Delete key",
                    "Cannot delete coordinate pair column '" + row.key() + "'.");
            return;
        }
        model.applyEdit(() -> model.removeAttributeKey(row.key()));
        writeActiveTagPrefs();
        updateStatus();
    }

    private void clearTagValue() {
        TagRow row = tagTable == null ? null : tagTable.getSelectionModel().getSelectedItem();
        if (row == null || model.getSelectedCount() == 0) {
            Dialogs.showWarningNotification(UI_NAME, "Select points and a tag key first.");
            return;
        }
        model.applyEdit(() -> model.setTagOnSelection(row.key(), ""));
        updateStatus();
    }

    private void writeActiveTagPrefs() {
        PointDisplayPrefs.saveActiveTagKeys(model.getAttributeKeys(), model.getActiveTagKeys());
    }

    private void toggleColorizeKey(String key) {
        if (key == null || model.isEmpty()) {
            return;
        }
        if (Objects.equals(colorizeKey, key)) {
            clearColorize();
            refreshTagTable();
            repaintViewer();
            return;
        }
        activateColorize(key);
        refreshTagTable();
        repaintViewer();
    }

    private void activateColorize(String key) {
        if (key == null || model.isEmpty() || !model.getAttributeKeys().contains(key)) {
            clearColorize();
            return;
        }
        List<String> values = model.distinctValuesForKey(key);
        Map<String, java.awt.Color> map = TagValueColormap.build(values, overlay.getSelectedColor());
        colorizeKey = key;
        overlay.setColorize(key, map);
        updateColormapButton();
        refreshColorizeLegendIfOpen();
    }

    private void clearColorize() {
        colorizeKey = null;
        overlay.clearColorize();
        if (colorizeLegendStage != null) {
            colorizeLegendStage.close();
        } else {
            disposeColorizeLegend();
        }
        updateColormapButton();
    }

    /**
     * Keep colorize in sync with the document: drop if key gone/deactivated; rebuild palette
     * when distinct values (or selected color) may have changed.
     */
    private void syncColorizeWithModel() {
        if (colorizeKey == null) {
            updateColormapButton();
            return;
        }
        if (model.isEmpty()
                || !model.getAttributeKeys().contains(colorizeKey)
                || !model.getActiveTagKeys().contains(colorizeKey)) {
            clearColorize();
            return;
        }
        activateColorize(colorizeKey);
    }

    private void updateColormapButton() {
        if (colormapButton == null) {
            return;
        }
        boolean on = colorizeKey != null;
        colormapButton.setVisible(on);
        colormapButton.setManaged(on);
        if (on) {
            colormapButton.setTooltip(new Tooltip(colorizeKey));
        }
    }

    private void toggleColorizeLegend() {
        if (colorizeKey == null) {
            return;
        }
        if (colorizeLegendStage != null && colorizeLegendStage.isShowing()) {
            colorizeLegendStage.hide();
            return;
        }
        showColorizeLegend();
    }

    private void showColorizeLegend() {
        if (colorizeKey == null) {
            return;
        }
        ensureColorizeLegend();
        refreshColorizeLegendContent();
        colorizeLegendStage.setTitle("Colorize: " + colorizeKey);
        colorizeLegendStage.show();
        colorizeLegendStage.toFront();
        colorizeLegendStage.requestFocus();
    }

    private void ensureColorizeLegend() {
        if (colorizeLegendStage != null) {
            return;
        }
        colorizeLegendGrid = new GridPane();
        colorizeLegendGrid.setHgap(12);
        colorizeLegendGrid.setVgap(6);
        colorizeLegendGrid.setPadding(new Insets(4));

        ScrollPane scroll = new ScrollPane(colorizeLegendGrid);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(280);
        scroll.setPrefViewportHeight(320);
        scroll.setMaxHeight(480);

        BorderPane pane = new BorderPane(scroll);
        pane.setPadding(new Insets(8));

        colorizeLegendStage = new Stage();
        colorizeLegendStage.setTitle(colorizeKey == null ? "Colorize" : "Colorize: " + colorizeKey);
        colorizeLegendStage.initOwner(getOwnerWindow());
        colorizeLegendStage.setScene(new javafx.scene.Scene(pane));
        colorizeLegendStage.setOnCloseRequest(e -> disposeColorizeLegend());
        colorizeLegendStage.setOnHidden(e -> disposeColorizeLegend());
    }

    private void refreshColorizeLegendIfOpen() {
        if (colorizeLegendStage != null && colorizeLegendStage.isShowing()) {
            colorizeLegendStage.setTitle("Colorize: " + colorizeKey);
            refreshColorizeLegendContent();
        }
    }

    private void refreshColorizeLegendContent() {
        if (colorizeLegendGrid == null) {
            return;
        }
        colorizeLegendGrid.getChildren().clear();
        Map<String, java.awt.Color> map = overlay.getColorByValue();
        if (map.isEmpty()) {
            return;
        }
        List<Map.Entry<String, java.awt.Color>> entries = new ArrayList<>(map.entrySet());
        int count = entries.size();
        int rowsPerColumn = count > 12 ? 12 : Math.max(1, count);
        int columns = (count + rowsPerColumn - 1) / rowsPerColumn;
        for (int i = 0; i < count; i++) {
            Map.Entry<String, java.awt.Color> entry = entries.get(i);
            int col = i / rowsPerColumn;
            int row = i % rowsPerColumn;
            colorizeLegendGrid.add(legendEntryNode(entry.getKey(), entry.getValue()), col, row);
        }
        // widen scroll when many columns
        if (colorizeLegendStage != null && colorizeLegendStage.getScene() != null
                && colorizeLegendStage.getScene().getRoot() instanceof BorderPane border
                && border.getCenter() instanceof ScrollPane scroll) {
            scroll.setPrefViewportWidth(Math.min(720, 160 + columns * 140.0));
        }
    }

    private static HBox legendEntryNode(String value, java.awt.Color awt) {
        Rectangle swatch = new Rectangle(14, 14);
        swatch.setFill(awtColorToFx(awt));
        swatch.setStroke(Color.gray(0.4));
        Label label = new Label(TagValueColormap.legendLabel(value));
        label.setWrapText(true);
        label.setMaxWidth(120);
        HBox row = new HBox(8, swatch, label);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private void disposeColorizeLegend() {
        colorizeLegendStage = null;
        colorizeLegendGrid = null;
    }

    private record TagRow(String key, String display, boolean conflict) {
    }

    private ComboBox<String> tagKeyCombo(boolean editable) {
        ComboBox<String> combo = new ComboBox<>();
        combo.setEditable(editable);
        combo.getItems().addAll(CoordPairColumns.taggableKeys(model.getAttributeKeys()));
        if (!model.getActiveTagKeys().isEmpty()) {
            combo.setValue(model.getActiveTagKeys().get(model.getActiveTagKeys().size() - 1));
        } else if (!combo.getItems().isEmpty()) {
            combo.setValue(combo.getItems().get(combo.getItems().size() - 1));
        }
        combo.setMaxWidth(Double.MAX_VALUE);
        return combo;
    }

    private String nextAutoAssignKey() {
        int index = 1;
        while (model.getAttributeKeys().contains("new_key_" + index)) {
            index++;
        }
        return "new_key_" + index;
    }

    private void showAutoAssignDialog() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        List<PathObject> selectedAnns = listAnnotations(true);
        List<PathObject> allAnns = listAnnotations(false);
        if (allAnns.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "No annotations with ROIs on this image.");
            return;
        }

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Assign Tags from Annotations");
        dialog.initOwner(getOwnerWindow());
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setHeaderText("Write PathClass (fallback: name) into one key.\n"
                + "Overlapping annotations: last annotation wins (document order).");

        ComboBox<String> keyCombo = tagKeyCombo(true);
        keyCombo.getSelectionModel().clearSelection();
        keyCombo.getEditor().setText(nextAutoAssignKey());
        ToggleGroup valueSource = new ToggleGroup();
        RadioButton classRadio = new RadioButton("PathClass (fallback: annotation name)");
        classRadio.setToggleGroup(valueSource);
        classRadio.setSelected(true);
        RadioButton nameRadio = new RadioButton("Annotation name");
        nameRadio.setToggleGroup(valueSource);

        ToggleGroup scope = new ToggleGroup();
        RadioButton selectedRadio = new RadioButton("Selected annotations"
                + (selectedAnns.isEmpty() ? " (none selected)" : " (" + selectedAnns.size() + ")"));
        selectedRadio.setToggleGroup(scope);
        selectedRadio.setSelected(!selectedAnns.isEmpty());
        RadioButton allRadio = new RadioButton("All annotations (" + allAnns.size() + ")");
        allRadio.setToggleGroup(scope);
        allRadio.setSelected(selectedAnns.isEmpty());

        VBox content = new VBox(8,
                new Label("Key"), keyCombo,
                classRadio, nameRadio,
                selectedRadio, allRadio);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(420);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Object okNode = dialog.getDialogPane().lookupButton(ButtonType.OK);
        if (okNode instanceof Button okButton) {
            okButton.addEventFilter(ActionEvent.ACTION, event -> {
                final String key;
                try {
                    key = SpatialCoordinateModel.normalizeNewKey(comboText(keyCombo));
                } catch (IllegalArgumentException ex) {
                    Dialogs.showErrorMessage("Assign tags", ex.getMessage());
                    event.consume();
                    return;
                }
                if (model.getAttributeKeys().contains(key) && model.hasAnyNonEmptyValue(key)) {
                    boolean overwrite = Dialogs.showYesNoDialog(
                            "Assign tags",
                            "Key '" + key + "' already contains data.\n\nContinue and overwrite values for points inside the chosen annotations?");
                    if (!overwrite) {
                        event.consume();
                    }
                }
            });
        }
        var result = dialog.showAndWait();
        if (result.isEmpty() || result.get() != ButtonType.OK) {
            return;
        }
        boolean useClass = classRadio.isSelected();
        List<PathObject> targets = allRadio.isSelected() ? allAnns : selectedAnns;
        if (targets.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "No matching annotations.");
            return;
        }
        List<PathObject> assignableTargets = confirmNonClosedAnnotations(targets);
        if (assignableTargets == null) {
            return;
        }
        if (assignableTargets.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "No closed annotations available to assign.");
            return;
        }
        List<SpatialCoordinateModel.LabeledShape> labeled = labeledShapes(assignableTargets, a -> autoAssignValue(a, useClass));
        labeled.removeIf(item -> item.value() == null || item.value().isBlank());
        if (labeled.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "No annotation produced a tag value.");
            return;
        }
        applyAssign(comboText(keyCombo), labeled, true);
    }

    private List<PathObject> confirmNonClosedAnnotations(List<PathObject> annotations) {
        if (annotations == null || annotations.isEmpty()) {
            return List.of();
        }
        List<PathObject> assignable = new ArrayList<>(annotations.size());
        int nonClosedCount = 0;
        for (PathObject annotation : annotations) {
            if (annotation == null || !annotation.hasROI()) {
                continue;
            }
            if (SpatialTagAssigner.isClosedShape(annotation.getROI().getShape())) {
                assignable.add(annotation);
            } else {
                nonClosedCount++;
            }
        }
        if (nonClosedCount == 0) {
            return assignable;
        }

        ButtonType continueType = new ButtonType("Continue", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelType = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Assign Tags from Annotations");
        dialog.initOwner(getOwnerWindow());
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setHeaderText(nonClosedCount + " non-closed annotation"
                + (nonClosedCount == 1 ? "" : "s")
                + " cannot be used for tag assignment.");
        dialog.setContentText("Continue and skip them, or cancel this assignment?");
        dialog.getDialogPane().getButtonTypes().setAll(continueType, cancelType);
        dialog.setOnShown(event -> {
            Object continueButton = dialog.getDialogPane().lookupButton(continueType);
            if (continueButton instanceof Button button) {
                button.setDefaultButton(false);
            }
            Object cancelButton = dialog.getDialogPane().lookupButton(cancelType);
            if (cancelButton instanceof Button button) {
                button.setDefaultButton(true);
            }
        });
        var result = dialog.showAndWait();
        if (result.isEmpty() || result.get() != continueType) {
            return null;
        }
        return assignable;
    }

    private void applyAssign(String rawKey, List<SpatialCoordinateModel.LabeledShape> labeled, boolean activateNew) {
        if (labeled == null || labeled.isEmpty()) {
            return;
        }
        final String key;
        try {
            key = SpatialCoordinateModel.normalizeNewKey(rawKey);
        } catch (IllegalArgumentException ex) {
            Dialogs.showErrorMessage("Assign tags", ex.getMessage());
            return;
        }
        boolean created = !model.getAttributeKeys().contains(key);
        List<SpatialPoint> pointsSnapshot = snapshotPoints();
        Task<Map<Integer, String>> task = new Task<>() {
            @Override
            protected Map<Integer, String> call() {
                int total = labeled.size();
                updateProgress(0, Math.max(1, total));
                updateMessage("Building spatial index...");
                return SpatialTagAssigner.assign(
                        pointsSnapshot,
                        labeled,
                        annotationIndex -> {
                            if (isCancelled()) {
                                return;
                            }
                            updateProgress(annotationIndex, Math.max(1, total));
                            updateMessage("Processing annotation " + Math.min(annotationIndex + 1, total) + " of " + total + "...");
                        },
                        this::isCancelled
                );
            }
        };
        Dialog<ButtonType> progressDialog = createAssignProgressDialog(task, labeled.size());
        task.setOnSucceeded(event -> {
            progressDialog.close();
            try {
                int[] updated = {0};
                model.applyEdit(() -> {
                    if (!model.getAttributeKeys().contains(key)) {
                        model.addAttributeKey(key, activateNew);
                    }
                    updated[0] = model.setTagByMap(key, task.getValue());
                });
                if (created) {
                    writeActiveTagPrefs();
                }
                updateStatus();
                repaintViewer();
                Dialogs.showInfoNotification(UI_NAME,
                        "Updated " + updated[0] + " point" + (updated[0] == 1 ? "" : "s") + " (" + key + ").");
            } catch (IllegalArgumentException ex) {
                Dialogs.showErrorMessage("Assign tags", ex.getMessage());
            }
        });
        task.setOnCancelled(event -> {
            progressDialog.close();
            Dialogs.showWarningNotification("Assign tags", "Assignment cancelled.");
        });
        task.setOnFailed(event -> {
            progressDialog.close();
            Throwable error = task.getException();
            logger.error("Failed to assign tags from annotations", error);
            if (error instanceof IllegalArgumentException ex) {
                Dialogs.showErrorMessage("Assign tags", ex.getMessage());
            } else {
                Dialogs.showErrorMessage("Assign tags",
                        error == null ? "Assignment failed." : error.getMessage());
            }
        });

        Thread worker = new Thread(task, "spatial-tag-assigner");
        worker.setDaemon(true);
        worker.start();
        progressDialog.show();
    }

    private List<SpatialPoint> snapshotPoints() {
        List<SpatialPoint> snapshot = new ArrayList<>(model.size());
        for (int i = 0; i < model.size(); i++) {
            SpatialPoint point = model.getPoint(i);
            snapshot.add(new SpatialPoint(point.getX(), point.getY()));
        }
        return snapshot;
    }

    private Dialog<ButtonType> createAssignProgressDialog(Task<?> task, int totalAnnotations) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Assign Tags from Annotations");
        dialog.initOwner(getOwnerWindow());
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setHeaderText("Assigning tags in the background for " + totalAnnotations + " annotation"
                + (totalAnnotations == 1 ? "" : "s") + ".");

        Label message = new Label("Preparing assignment...");
        message.textProperty().bind(task.messageProperty());
        ProgressBar progressBar = new ProgressBar();
        progressBar.setMaxWidth(Double.MAX_VALUE);
        progressBar.progressProperty().bind(task.progressProperty());

        VBox content = new VBox(8, message, progressBar);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(420);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);
        dialog.setOnCloseRequest(event -> task.cancel());
        Button cancelButton = (Button) dialog.getDialogPane().lookupButton(ButtonType.CANCEL);
        cancelButton.setOnAction(event -> {
            event.consume();
            task.cancel();
        });
        return dialog;
    }

    private static String comboText(ComboBox<String> combo) {
        if (combo.isEditable() && combo.getEditor().getText() != null && !combo.getEditor().getText().isBlank()) {
            return combo.getEditor().getText().trim();
        }
        return combo.getValue();
    }

    private List<PathObject> listAnnotations(boolean selectedOnly) {
        QuPathViewer viewer = qupath.getViewer();
        if (viewer == null || viewer.getHierarchy() == null) {
            return List.of();
        }
        PathObjectHierarchy hierarchy = viewer.getHierarchy();
        List<PathObject> anns = new ArrayList<>();
        Collection<PathObject> source = selectedOnly
                ? hierarchy.getSelectionModel().getSelectedObjects()
                : hierarchy.getAnnotationObjects();
        for (PathObject object : source) {
            if (object != null && object.isAnnotation() && object.hasROI()) {
                anns.add(object);
            }
        }
        return anns;
    }

    private void showNonClosedAnnotationsBrowser() {
        QuPathViewer viewer = qupath.getViewer();
        if (viewer == null || viewer.getHierarchy() == null) {
            Dialogs.showWarningNotification("Non-closed annotations", "Open an image first.");
            return;
        }
        List<PathObject> nonClosed = listNonClosedAnnotations(viewer.getHierarchy());
        if (nonClosed.isEmpty()) {
            Dialogs.showInfoNotification("Non-closed annotations", "No non-closed annotations found.");
            return;
        }
        ensureNonClosedAnnotationsBrowser();
        attachNonClosedBrowserHierarchy(viewer.getHierarchy());
        refreshNonClosedAnnotationsBrowser(nonClosedBrowserCurrentId, nonClosedBrowserCurrentIndex, true);
        nonClosedBrowserStage.show();
        nonClosedBrowserStage.toFront();
        nonClosedBrowserStage.requestFocus();
    }

    private void ensureNonClosedAnnotationsBrowser() {
        if (nonClosedBrowserStage != null) {
            return;
        }
        nonClosedBrowserCountLabel = new Label();
        nonClosedBrowserPositionLabel = new Label();
        nonClosedBrowserNameLabel = new Label();
        nonClosedBrowserNameLabel.setWrapText(true);

        nonClosedBrowserFirstButton = new Button("First");
        nonClosedBrowserFirstButton.setOnAction(e -> navigateNonClosedAnnotations(0));
        nonClosedBrowserPrevButton = new Button("Prev");
        nonClosedBrowserPrevButton.setOnAction(e -> navigateNonClosedAnnotations(nonClosedBrowserCurrentIndex - 1));
        nonClosedBrowserNextButton = new Button("Next");
        nonClosedBrowserNextButton.setOnAction(e -> navigateNonClosedAnnotations(nonClosedBrowserCurrentIndex + 1));
        nonClosedBrowserLastButton = new Button("Last");
        nonClosedBrowserLastButton.setOnAction(e -> navigateNonClosedAnnotations(Integer.MAX_VALUE));
        Button closeButton = new Button("Close");
        closeButton.setOnAction(e -> nonClosedBrowserStage.close());

        HBox buttonRow = new HBox(6,
                nonClosedBrowserFirstButton,
                nonClosedBrowserPrevButton,
                nonClosedBrowserNextButton,
                nonClosedBrowserLastButton,
                closeButton);
        buttonRow.setAlignment(Pos.CENTER_LEFT);

        VBox content = new VBox(8,
                nonClosedBrowserCountLabel,
                nonClosedBrowserPositionLabel,
                nonClosedBrowserNameLabel,
                buttonRow);
        content.setPadding(new Insets(12));

        BorderPane pane = new BorderPane(content);
        nonClosedBrowserStage = new Stage();
        nonClosedBrowserStage.setTitle("Non-Closed Annotations");
        nonClosedBrowserStage.initOwner(getOwnerWindow());
        nonClosedBrowserStage.setScene(new javafx.scene.Scene(pane));
        nonClosedBrowserStage.setOnCloseRequest(e -> disposeNonClosedBrowser());
        nonClosedBrowserStage.setOnHidden(e -> disposeNonClosedBrowser());
    }

    private void navigateNonClosedAnnotations(int requestedIndex) {
        // Button navigation must follow the requested index. Keep ID lookup only for
        // live hierarchy refreshes (delete/redraw) so surviving objects stay current.
        refreshNonClosedAnnotationsBrowser(null, requestedIndex, true);
    }

    private void refreshNonClosedAnnotationsBrowser(UUID preferredId, int preferredIndex, boolean centerViewer) {
        if (nonClosedBrowserStage == null) {
            return;
        }
        QuPathViewer viewer = qupath.getViewer();
        if (viewer == null || viewer.getHierarchy() == null) {
            updateNonClosedAnnotationsBrowserState(List.of(), -1);
            return;
        }
        attachNonClosedBrowserHierarchy(viewer.getHierarchy());
        List<PathObject> nonClosed = listNonClosedAnnotations(viewer.getHierarchy());
        int resolvedIndex = resolveNonClosedAnnotationIndex(nonClosed, preferredId, preferredIndex);
        updateNonClosedAnnotationsBrowserState(nonClosed, resolvedIndex);
        boolean currentGone = preferredId != null
                && nonClosed.stream().noneMatch(object -> Objects.equals(object.getID(), preferredId));
        if ((centerViewer || currentGone) && resolvedIndex >= 0 && resolvedIndex < nonClosed.size()) {
            focusOnAnnotation(viewer, nonClosed.get(resolvedIndex));
        }
    }

    private void updateNonClosedAnnotationsBrowserState(List<PathObject> nonClosed, int resolvedIndex) {
        int count = nonClosed == null ? 0 : nonClosed.size();
        if (nonClosedBrowserCountLabel == null) {
            return;
        }
        nonClosedBrowserCountLabel.setText(count + " non-closed annotation" + (count == 1 ? "" : "s"));
        if (count == 0 || resolvedIndex < 0 || resolvedIndex >= count) {
            nonClosedBrowserCurrentId = null;
            nonClosedBrowserCurrentIndex = 0;
            nonClosedBrowserPositionLabel.setText("0 / 0");
            nonClosedBrowserNameLabel.setText("No non-closed annotations remain.");
            setNonClosedNavigationDisabled(true, true, true, true);
            return;
        }
        PathObject current = nonClosed.get(resolvedIndex);
        nonClosedBrowserCurrentId = current.getID();
        nonClosedBrowserCurrentIndex = resolvedIndex;
        nonClosedBrowserPositionLabel.setText((resolvedIndex + 1) + " / " + count);
        nonClosedBrowserNameLabel.setText(nonClosedAnnotationLabel(current));
        setNonClosedNavigationDisabled(
                resolvedIndex == 0,
                resolvedIndex == 0,
                resolvedIndex == count - 1,
                resolvedIndex == count - 1
        );
    }

    private void setNonClosedNavigationDisabled(boolean firstDisabled, boolean prevDisabled,
                                                boolean nextDisabled, boolean lastDisabled) {
        if (nonClosedBrowserFirstButton != null) {
            nonClosedBrowserFirstButton.setDisable(firstDisabled);
        }
        if (nonClosedBrowserPrevButton != null) {
            nonClosedBrowserPrevButton.setDisable(prevDisabled);
        }
        if (nonClosedBrowserNextButton != null) {
            nonClosedBrowserNextButton.setDisable(nextDisabled);
        }
        if (nonClosedBrowserLastButton != null) {
            nonClosedBrowserLastButton.setDisable(lastDisabled);
        }
    }

    private static int resolveNonClosedAnnotationIndex(List<PathObject> nonClosed, UUID preferredId, int preferredIndex) {
        if (nonClosed == null || nonClosed.isEmpty()) {
            return -1;
        }
        if (preferredId != null) {
            for (int i = 0; i < nonClosed.size(); i++) {
                if (Objects.equals(nonClosed.get(i).getID(), preferredId)) {
                    return i;
                }
            }
        }
        if (preferredIndex == Integer.MAX_VALUE) {
            return nonClosed.size() - 1;
        }
        return Math.max(0, Math.min(preferredIndex, nonClosed.size() - 1));
    }

    private static List<PathObject> listNonClosedAnnotations(PathObjectHierarchy hierarchy) {
        if (hierarchy == null) {
            return List.of();
        }
        List<PathObject> nonClosed = new ArrayList<>();
        for (PathObject annotation : hierarchy.getAnnotationObjects()) {
            if (annotation != null && annotation.hasROI()
                    && !SpatialTagAssigner.isClosedShape(annotation.getROI().getShape())) {
                nonClosed.add(annotation);
            }
        }
        return nonClosed;
    }

    private void attachNonClosedBrowserHierarchy(PathObjectHierarchy hierarchy) {
        if (hierarchy == nonClosedBrowserHierarchy && nonClosedBrowserHierarchyListener != null) {
            return;
        }
        detachNonClosedBrowserHierarchy();
        if (hierarchy == null) {
            return;
        }
        nonClosedBrowserHierarchy = hierarchy;
        nonClosedBrowserHierarchyListener = event -> Platform.runLater(
                () -> refreshNonClosedAnnotationsBrowser(nonClosedBrowserCurrentId, nonClosedBrowserCurrentIndex, false));
        hierarchy.addListener(nonClosedBrowserHierarchyListener);
    }

    private void detachNonClosedBrowserHierarchy() {
        if (nonClosedBrowserHierarchy != null && nonClosedBrowserHierarchyListener != null) {
            nonClosedBrowserHierarchy.removeListener(nonClosedBrowserHierarchyListener);
        }
        nonClosedBrowserHierarchy = null;
        nonClosedBrowserHierarchyListener = null;
    }

    private void disposeNonClosedBrowser() {
        detachNonClosedBrowserHierarchy();
        nonClosedBrowserStage = null;
        nonClosedBrowserCountLabel = null;
        nonClosedBrowserPositionLabel = null;
        nonClosedBrowserNameLabel = null;
        nonClosedBrowserFirstButton = null;
        nonClosedBrowserPrevButton = null;
        nonClosedBrowserNextButton = null;
        nonClosedBrowserLastButton = null;
        nonClosedBrowserCurrentId = null;
        nonClosedBrowserCurrentIndex = 0;
    }

    private void focusOnAnnotation(QuPathViewer viewer, PathObject annotation) {
        if (viewer == null || annotation == null || !annotation.hasROI()) {
            return;
        }
        viewer.setSelectedObject(annotation);
        viewer.centerROI(annotation.getROI());
        viewer.repaint();
    }

    private static String nonClosedAnnotationLabel(PathObject annotation) {
        if (annotation == null) {
            return "";
        }
        String name = annotation.getName();
        if (name != null && !name.isBlank()) {
            return name;
        }
        String displayed = annotation.getDisplayedName();
        return displayed == null || displayed.isBlank() ? "(unnamed annotation)" : displayed;
    }

    private static List<SpatialCoordinateModel.LabeledShape> labeledShapes(
            List<PathObject> annotations, java.util.function.Function<PathObject, String> valueFn) {
        List<SpatialCoordinateModel.LabeledShape> items = new ArrayList<>();
        for (PathObject object : annotations) {
            if (object == null || !object.hasROI()) {
                continue;
            }
            items.add(new SpatialCoordinateModel.LabeledShape(object.getROI().getShape(), valueFn.apply(object)));
        }
        return items;
    }

    private static String autoAssignValue(PathObject object, boolean usePathClass) {
        if (usePathClass) {
            PathClass pathClass = object.getPathClass();
            if (pathClass != null && pathClass != PathClass.NULL_CLASS) {
                String text = pathClass.toString();
                if (text != null && !text.isBlank()) {
                    return text;
                }
            }
        }
        String name = object.getName();
        if (name != null && !name.isBlank()) {
            return name;
        }
        String displayed = object.getDisplayedName();
        return displayed == null ? "" : displayed;
    }

    private void rotateAllPoints180() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        model.applyEdit(model::rotateAll180);
        updateStatus();
        repaintViewer();
        hintIfOutsideImage();
        Dialogs.showInfoNotification(UI_NAME,
                "Rotated all points 180° about the bounding-box center.");
    }

    private void showPointSettingsDialog() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Settings");
        dialog.initOwner(getOwnerWindow());
        dialog.initModality(Modality.APPLICATION_MODAL);

        java.awt.Color awt = overlay.getPointColor();
        ColorPicker colorPicker = new ColorPicker(awtColorToFx(awt));
        colorPicker.setTooltip(new Tooltip("Color of unselected points"));

        java.awt.Color selAwt = overlay.getSelectedColor();
        ColorPicker selectedColorPicker = new ColorPicker(awtColorToFx(selAwt));
        selectedColorPicker.setTooltip(new Tooltip("Color of selected points"));

        Slider sizeSlider = new Slider(0.25, 8.0, overlay.getPointSizeScale());
        sizeSlider.setMajorTickUnit(1.0);
        sizeSlider.setMinorTickCount(3);
        sizeSlider.setShowTickMarks(true);
        sizeSlider.setShowTickLabels(true);
        sizeSlider.setBlockIncrement(0.25);
        sizeSlider.setPrefWidth(160);
        Label sizeValue = new Label(String.format("%.2f×", sizeSlider.getValue()));

        CheckBox displayDownsampleCheck = new CheckBox("Downsampling for display");
        displayDownsampleCheck.setSelected(overlay.isDisplayDownsampling());
        displayDownsampleCheck.setTooltip(new Tooltip(
                "When on, thin points for performance. When off, draw every in-view point."));

        TextField downsampleField = new TextField(formatDownsample(overlay.getDownsampleScale()));
        downsampleField.setPrefWidth(80);
        downsampleField.setDisable(!overlay.isDisplayDownsampling());
        downsampleField.setTooltip(new Tooltip(
                "LOD density multiplier (0.01–8). Higher = fewer points drawn. 1 = default."));

        Runnable applyAndPersist = () -> {
            overlay.setPointColor(fxColorToAwt(colorPicker.getValue()));
            overlay.setSelectedColor(fxColorToAwt(selectedColorPicker.getValue()));
            overlay.setPointSizeScale(sizeSlider.getValue());
            overlay.setDisplayDownsampling(displayDownsampleCheck.isSelected());
            overlay.saveDisplayPrefs();
            if (colorizeKey != null) {
                activateColorize(colorizeKey);
            }
            repaintViewer();
        };

        Runnable applyDownsample = () -> {
            if (!displayDownsampleCheck.isSelected()) {
                return;
            }
            Double parsed = parseDownsample(downsampleField.getText());
            if (parsed == null) {
                downsampleField.setText(formatDownsample(overlay.getDownsampleScale()));
                return;
            }
            double clamped = PointDisplayPrefs.clampDownsample(parsed);
            downsampleField.setText(formatDownsample(clamped));
            if (Math.abs(clamped - overlay.getDownsampleScale()) < 1e-9) {
                return;
            }
            overlay.setDownsampleScale(clamped);
            applyAndPersist.run();
        };

        sizeSlider.valueProperty().addListener((obs, oldV, newV) -> {
            sizeValue.setText(String.format("%.2f×", newV.doubleValue()));
            applyAndPersist.run();
        });
        colorPicker.valueProperty().addListener((obs, oldV, newV) -> applyAndPersist.run());
        selectedColorPicker.valueProperty().addListener((obs, oldV, newV) -> applyAndPersist.run());
        displayDownsampleCheck.selectedProperty().addListener((obs, oldV, enabled) -> {
            downsampleField.setDisable(!enabled);
            applyAndPersist.run();
        });
        downsampleField.setOnAction(e -> applyDownsample.run());
        downsampleField.focusedProperty().addListener((obs, was, focused) -> {
            if (!focused) {
                applyDownsample.run();
            }
        });

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));
        ColumnConstraints c0 = new ColumnConstraints();
        c0.setHgrow(Priority.NEVER);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(c0, c1);
        grid.add(new Label("Point color"), 0, 0);
        grid.add(colorPicker, 1, 0);
        grid.add(new Label("Selected color"), 0, 1);
        grid.add(selectedColorPicker, 1, 1);
        grid.add(new Label("Point size"), 0, 2);
        HBox sizeRow = new HBox(8, sizeSlider, sizeValue);
        sizeRow.setAlignment(Pos.CENTER_LEFT);
        grid.add(sizeRow, 1, 2);
        grid.add(displayDownsampleCheck, 0, 3, 2, 1);
        grid.add(new Label("Scale"), 0, 4);
        grid.add(downsampleField, 1, 4);

        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().setPrefWidth(360);
        dialog.getDialogPane().setMaxWidth(360);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }

    private static Color awtColorToFx(java.awt.Color awt) {
        return Color.rgb(awt.getRed(), awt.getGreen(), awt.getBlue(), awt.getAlpha() / 255.0);
    }

    private static java.awt.Color fxColorToAwt(Color fx) {
        int alpha = (int) Math.round(fx.getOpacity() * 255.0);
        return ColorToolsAwt.getCachedColor(
                (int) Math.round(fx.getRed() * 255),
                (int) Math.round(fx.getGreen() * 255),
                (int) Math.round(fx.getBlue() * 255),
                alpha);
    }

    private static String formatDownsample(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9) {
            return String.format("%.0f", value);
        }
        return String.format("%.2f", value);
    }

    private static Double parseDownsample(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            double value = Double.parseDouble(text.trim());
            if (!Double.isFinite(value) || value <= 0) {
                return null;
            }
            return value;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void showDocumentInfoDialog() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Document info");
        dialog.initOwner(getOwnerWindow());
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setHeaderText("Loaded document");

        String pathText = model.hasCurrentPath() ? model.getCurrentPath() : "(no path)";
        Label pathLabel = new Label("File: " + pathText);
        pathLabel.setWrapText(true);

        Label tagsLabel = new Label("Active tags: " + String.join(", ", model.getActiveTagKeys()));
        tagsLabel.setWrapText(true);
        Label xyLabel = new Label("XY source: " + model.getXySuffixLabel());
        Label attrsLabel = new Label("Columns: " + String.join(", ", model.getAttributeKeys()));
        attrsLabel.setWrapText(true);

        var bounds = model.getBounds();
        String boundsText = bounds == null
                ? "Point cloud bounds: (none)"
                : String.format(
                "Point cloud axis-aligned bounds (image px):\n"
                        + "  min X = %.0f px, min Y = %.0f px\n"
                        + "  max X = %.0f px, max Y = %.0f px",
                bounds.getMinX(), bounds.getMinY(), bounds.getMaxX(), bounds.getMaxY());
        Label boundsLabel = new Label(boundsText);
        boundsLabel.setWrapText(true);

        VBox content = new VBox(10, pathLabel, attrsLabel, tagsLabel, xyLabel, boundsLabel);
        content.setPadding(new Insets(8, 4, 4, 4));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(420);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }

    private ImagePixelSize.Result currentImagePixelSize() {
        QuPathViewer viewer = qupath.getViewer();
        if (viewer == null || viewer.getServer() == null) {
            return ImagePixelSize.fromServer(null);
        }
        return ImagePixelSize.fromServer(viewer.getServer());
    }

    private double[] imageWidthHeight() {
        QuPathViewer viewer = qupath.getViewer();
        if (viewer == null || viewer.getServer() == null) {
            return null;
        }
        return new double[]{viewer.getServer().getWidth(), viewer.getServer().getHeight()};
    }

    private void hintIfOutsideImage() {
        double[] size = imageWidthHeight();
        if (size == null || model.isEmpty()) {
            return;
        }
        if (model.anyPointOutsideImage(size[0], size[1])) {
            Dialogs.showInfoNotification(UI_NAME,
                    "Some points lie outside the image. Use Center… to move the cloud onto the slide.");
        }
    }

    private void openCsv() {
        if (!confirmDiscardIfDirty()) {
            return;
        }
        File initialDir = PointDisplayPrefs.loadLastCsvDirectory();
        File file = FileChoosers.promptForFile(
                getOwnerStage(),
                "Open CSV",
                initialDir,
                FileChoosers.createExtensionFilter("CSV spatial coordinates", "*.csv")
        );
        if (file == null) {
            return;
        }
        PointDisplayPrefs.saveLastCsvDirectory(file);
        try {
            CsvCoordinateIO.CsvDocument doc = CsvCoordinateIO.read(file.toPath());
            List<String> active;
            List<String> taggable = CoordPairColumns.taggableKeys(doc.attributeKeys());
            var fromPrefs = PointDisplayPrefs.loadActiveTagKeys(doc.attributeKeys());
            if (fromPrefs.isPresent()) {
                active = fromPrefs.get();
            } else if (taggable.isEmpty()) {
                active = List.of();
                PointDisplayPrefs.saveActiveTagKeys(doc.attributeKeys(), active);
            } else {
                List<String> chosen = promptTagColumns(
                        taggable,
                        PointDisplayPrefs.suggestedActiveTagKeys(doc.attributeKeys()),
                        firstSamplePoints(doc.points()),
                        doc.points().size(),
                        "Tag columns");
                if (chosen == null) {
                    return;
                }
                active = chosen;
                PointDisplayPrefs.saveActiveTagKeys(doc.attributeKeys(), active);
            }
            String xySuffix = resolveXySuffixForOpen(doc);
            if (xySuffix == null) {
                return;
            }
            if (xySuffix.isEmpty()) {
                // Only bare: force Clone before finishing Open
                String cloneSuffix = promptCloneSuffix(doc.attributeKeys(), "");
                if (cloneSuffix == null) {
                    return;
                }
                loadDocument(doc, file.toPath(), active, null);
                try {
                    model.clonePositions(cloneSuffix);
                } catch (RuntimeException ex) {
                    Dialogs.showErrorMessage("Clone position…", ex.getMessage());
                    return;
                }
                PointDisplayPrefs.saveXySuffix(model.getAttributeKeys(), model.getXySuffix());
                updateStatus();
                repaintViewer();
                hintIfOutsideImage();
                return;
            }
            PointDisplayPrefs.saveXySuffix(doc.attributeKeys(), xySuffix);
            loadDocument(doc, file.toPath(), active, xySuffix);
        } catch (IOException ex) {
            Dialogs.showErrorMessage("Open CSV", ex);
            logger.error("Failed to open CSV", ex);
        }
    }

    /**
     * @return non-blank suffix to apply, empty string meaning only-bare (caller must Clone),
     *         or {@code null} if cancelled
     */
    private String resolveXySuffixForOpen(CsvCoordinateIO.CsvDocument doc) {
        List<CoordPairColumns.CoordPair> suffixes = CoordPairColumns.suffixPairs(doc.attributeKeys());
        if (suffixes.isEmpty()) {
            return "";
        }
        if (suffixes.size() == 1) {
            return suffixes.get(0).suffix();
        }
        Optional<String> fromPrefs = PointDisplayPrefs.loadXySuffix(doc.attributeKeys())
                .filter(s -> s != null && !s.isBlank())
                .filter(s -> CoordPairColumns.resolve(s, suffixes).isPresent());
        if (fromPrefs.isPresent()) {
            return fromPrefs.get();
        }
        return promptXySource(suffixes, doc.points(), "XY position source");
    }

    /**
     * @return selected suffix, or {@code null} if cancelled
     */
    private String promptXySource(List<CoordPairColumns.CoordPair> pairs, List<SpatialPoint> samplePoints,
                                  String title) {
        return promptXySource(pairs, samplePoints, title, null);
    }

    /**
     * @param preferredSuffix preselected pair when present (e.g. current source on Reselect); otherwise first pair
     * @return selected suffix, or {@code null} if cancelled
     */
    private String promptXySource(List<CoordPairColumns.CoordPair> pairs, List<SpatialPoint> samplePoints,
                                  String title, String preferredSuffix) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.initOwner(qupath.getStage());
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setHeaderText("Choose which suffix pair drives live point positions.\n"
                + "Bare x/y stay protected. Use Clone position… to copy bare into a new suffix.");

        ToggleGroup group = new ToggleGroup();
        VBox choices = new VBox(8);
        Map<RadioButton, String> suffixByRadio = new LinkedHashMap<>();
        List<SpatialPoint> samples = samplePoints == null ? List.of() : samplePoints;
        int previewCount = Math.min(3, samples.size());
        RadioButton preferredRadio = null;
        for (CoordPairColumns.CoordPair pair : pairs) {
            String preview = previewPairValues(pair, samples, previewCount);
            RadioButton radio = new RadioButton(pair.displayName() + "  →  xy: " + pair.label());
            radio.setMnemonicParsing(false);
            radio.setToggleGroup(group);
            radio.setWrapText(true);
            suffixByRadio.put(radio, pair.suffix());
            Label previewLabel = new Label(preview);
            previewLabel.setStyle("-fx-text-fill: -fx-text-base-color; -fx-opacity: 0.75;");
            previewLabel.setWrapText(true);
            VBox block = new VBox(2, radio, previewLabel);
            block.setPadding(new Insets(0, 0, 0, 8));
            choices.getChildren().add(block);
            if (preferredSuffix != null && pair.suffix().equalsIgnoreCase(preferredSuffix)) {
                preferredRadio = radio;
            }
        }
        if (preferredRadio != null) {
            preferredRadio.setSelected(true);
        } else if (!choices.getChildren().isEmpty() && group.getSelectedToggle() == null) {
            for (RadioButton radio : suffixByRadio.keySet()) {
                radio.setSelected(true);
                break;
            }
        }

        ScrollPane scroll = new ScrollPane(choices);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(Math.min(320, 48 + pairs.size() * 56));
        dialog.getDialogPane().setContent(scroll);
        dialog.getDialogPane().setPrefWidth(480);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        var result = dialog.showAndWait();
        if (result.isEmpty() || result.get() != ButtonType.OK) {
            return null;
        }
        Toggle selected = group.getSelectedToggle();
        if (!(selected instanceof RadioButton radio)) {
            return null;
        }
        return suffixByRadio.get(radio);
    }

    private static String previewPairValues(CoordPairColumns.CoordPair pair, List<SpatialPoint> samples,
                                            int previewCount) {
        if (samples.isEmpty() || previewCount <= 0) {
            return "  (no preview)";
        }
        StringBuilder sb = new StringBuilder("  preview: ");
        for (int i = 0; i < previewCount; i++) {
            SpatialPoint point = samples.get(i);
            double x;
            double y;
            if (pair.isBare()) {
                x = point.getX();
                y = point.getY();
            } else {
                x = parsePreviewDouble(point.getAttribute(pair.xName()));
                y = parsePreviewDouble(point.getAttribute(pair.yName()));
            }
            if (i > 0) {
                sb.append("; ");
            }
            sb.append(CoordPairColumns.formatCoord(x)).append(',').append(CoordPairColumns.formatCoord(y));
        }
        if (samples.size() > previewCount) {
            sb.append("; …");
        }
        return sb.toString();
    }

    private static double parsePreviewDouble(String value) {
        if (value == null || value.isBlank()) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private void importObjectsFromFile() {
        QuPathViewer viewer = qupath.getViewer();
        if (viewer == null || viewer.getImageData() == null) {
            Dialogs.showWarningNotification("Import objects", "Open an image first.");
            return;
        }
        File initialDir = PointDisplayPrefs.loadLastObjectImportDirectory();
        File file = FileChoosers.promptForFile(
                getOwnerStage(),
                "Import Objects",
                initialDir,
                FileChoosers.createExtensionFilter("QuPath/GeoJSON objects", "*.qpdata", "*.geojson", "*.json", "*.zip"),
                FileChoosers.createExtensionFilter("All files", "*.*")
        );
        if (file == null) {
            return;
        }
        PointDisplayPrefs.saveLastObjectImportDirectory(file);
        try {
            InteractiveObjectImporter.promptToImportObjectsFromFile(viewer.getImageData(), file);
        } catch (Exception ex) {
            Dialogs.showErrorMessage("Import objects", ex);
            logger.error("Failed to import objects from file {}", file, ex);
        }
    }

    /**
     * @return selected keys in attribute order, or {@code null} if cancelled
     */
    private List<String> promptTagColumns(List<String> attributeKeys, Collection<String> prefill,
                                          List<SpatialPoint> samplePoints, int totalPointCount, String title) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.initOwner(qupath.getStage());
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setHeaderText("Choose active tags (search / tags panel). First 5 rows are a preview.\n"
                + "Unchecked columns stay on every point and in Save CSV.");

        Set<String> check = prefill == null ? Set.of() : new LinkedHashSet<>(prefill);
        Map<String, CheckBox> boxes = new LinkedHashMap<>();
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(4);
        grid.setPadding(new Insets(8));

        int col = 0;
        for (String key : attributeKeys) {
            CheckBox cb = new CheckBox(key);
            cb.setMnemonicParsing(false);
            cb.setSelected(check.contains(key));
            cb.setWrapText(false);
            boxes.put(key, cb);
            grid.add(cb, col, 0);
            col++;
        }

        List<SpatialPoint> samples = samplePoints == null ? List.of() : samplePoints;
        int sampleCount = Math.min(5, samples.size());
        for (int row = 0; row < sampleCount; row++) {
            SpatialPoint point = samples.get(row);
            for (int c = 0; c < attributeKeys.size(); c++) {
                Label cell = new Label(point.getAttribute(attributeKeys.get(c)));
                cell.setMaxWidth(160);
                cell.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
                grid.add(cell, c, row + 1);
            }
        }
        boolean truncated = totalPointCount > sampleCount;
        if (truncated) {
            for (int c = 0; c < attributeKeys.size(); c++) {
                grid.add(new Label("..."), c, sampleCount + 1);
            }
        }

        int previewRows = sampleCount + (truncated ? 1 : 0);
        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(false);
        scroll.setFitToHeight(true);
        scroll.setPrefWidth(700);
        scroll.setPrefHeight(Math.min(240, 40 + 24 * Math.max(1, previewRows) + 16));
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        dialog.getDialogPane().setContent(scroll);
        dialog.getDialogPane().setPrefWidth(720);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        var result = dialog.showAndWait();
        if (result.isEmpty() || result.get() != ButtonType.OK) {
            return null;
        }
        List<String> chosen = new ArrayList<>();
        for (String key : attributeKeys) {
            if (boxes.get(key).isSelected()) {
                chosen.add(key);
            }
        }
        return chosen;
    }

    private static List<SpatialPoint> firstSamplePoints(List<SpatialPoint> points) {
        if (points == null || points.isEmpty()) {
            return List.of();
        }
        return points.subList(0, Math.min(5, points.size()));
    }

    private List<SpatialPoint> firstSamplePointsFromModel() {
        int n = Math.min(5, model.size());
        List<SpatialPoint> samples = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            samples.add(model.getPoint(i));
        }
        return samples;
    }

    private void reselectTagColumns() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        List<String> taggable = CoordPairColumns.taggableKeys(model.getAttributeKeys());
        List<String> chosen = promptTagColumns(
                taggable, model.getActiveTagKeys(),
                firstSamplePointsFromModel(), model.size(), "Reselect tag columns");
        if (chosen == null) {
            return;
        }
        model.setActiveTagKeys(chosen);
        PointDisplayPrefs.saveActiveTagKeys(model.getAttributeKeys(), chosen);
        updateStatus();
    }

    private void reselectXySource() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        List<CoordPairColumns.CoordPair> suffixes = model.getXySuffixPairs();
        if (suffixes.size() < 2) {
            Dialogs.showInfoNotification("Reselect XY source",
                    "Need at least two suffix pairs (e.g. he and masson). Use Clone position… to add another.");
            return;
        }
        String chosen = promptXySource(
                suffixes, firstSamplePointsFromModel(), "Reselect XY source", model.getXySuffix());
        if (chosen == null) {
            return;
        }
        try {
            model.applyXySource(chosen);
        } catch (RuntimeException ex) {
            Dialogs.showErrorMessage("Reselect XY source", ex.getMessage());
            return;
        }
        PointDisplayPrefs.saveXySuffix(model.getAttributeKeys(), model.getXySuffix());
        updateStatus();
        repaintViewer();
    }

    /**
     * @return validated suffix, or {@code null} if cancelled / invalid
     */
    private String promptCloneSuffix(Collection<String> attributeKeys, String initial) {
        TextInputDialog dialog = new TextInputDialog(initial == null ? "" : initial);
        dialog.setTitle("Clone position…");
        dialog.setHeaderText("Copy bare x/y into x_<suffix> / y_<suffix> and use that as the live source.\n"
                + "Does not write the file; use Save afterward. Suffix: [A-Za-z0-9_]+");
        dialog.setContentText("Suffix");
        dialog.initOwner(getOwnerWindow());
        var result = dialog.showAndWait();
        if (result.isEmpty()) {
            return null;
        }
        String suffix;
        try {
            suffix = CoordPairColumns.validateSuffix(result.get());
        } catch (IllegalArgumentException ex) {
            Dialogs.showErrorMessage("Clone position…", ex.getMessage());
            return null;
        }
        if (CoordPairColumns.hasPair(suffix, attributeKeys)) {
            boolean overwrite = Dialogs.showYesNoDialog(
                    "Overwrite XY columns",
                    "Overwrite existing x_" + suffix + " / y_" + suffix + " with bare x/y?");
            if (!overwrite) {
                return null;
            }
        }
        return suffix;
    }

    private boolean clonePosition() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return false;
        }
        String suffix = promptCloneSuffix(model.getAttributeKeys(), "");
        if (suffix == null) {
            return false;
        }
        try {
            model.clonePositions(suffix);
        } catch (RuntimeException ex) {
            Dialogs.showErrorMessage("Clone position…", ex.getMessage());
            return false;
        }
        PointDisplayPrefs.saveXySuffix(model.getAttributeKeys(), model.getXySuffix());
        Dialogs.showInfoNotification(UI_NAME,
                "Cloned bare x/y to xy: " + model.getXySuffixLabel() + " (Save to write the CSV).");
        updateStatus();
        repaintViewer();
        return true;
    }

    private boolean saveCsv() {
        if (model.isEmpty() || !model.hasCurrentPath()) {
            Dialogs.showWarningNotification(UI_NAME, "Nothing to save.");
            return false;
        }
        if (model.isBareXySource()) {
            return offerCloneThenSave(false);
        }
        try {
            model.save();
            Dialogs.showInfoNotification(UI_NAME, "Saved " + model.size() + " points.");
            updateStatus();
            return true;
        } catch (SpatialCoordinateModel.BareSourceSaveException ex) {
            return offerCloneThenSave(false);
        } catch (IOException ex) {
            Dialogs.showErrorMessage("Save CSV", ex);
            logger.error("Failed to save CSV", ex);
            return false;
        }
    }

    private boolean saveCsvAs() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Nothing to save.");
            return false;
        }
        if (model.isBareXySource()) {
            return offerCloneThenSave(true);
        }
        String defaultName = "points.csv";
        if (model.hasCurrentPath()) {
            defaultName = Path.of(model.getCurrentPath()).getFileName().toString();
        }
        File lastDir = PointDisplayPrefs.loadLastCsvDirectory();
        File initial = lastDir != null ? new File(lastDir, defaultName) : new File(defaultName);
        File file = FileChoosers.promptToSaveFile(
                getOwnerStage(),
                "Save As",
                initial,
                FileChoosers.createExtensionFilter("CSV spatial coordinates", "*.csv")
        );
        if (file == null) {
            return false;
        }
        PointDisplayPrefs.saveLastCsvDirectory(file);
        try {
            model.saveAs(file.toPath());
            PointDisplayPrefs.saveActiveTagKeys(model.getAttributeKeys(), model.getActiveTagKeys());
            PointDisplayPrefs.saveXySuffix(model.getAttributeKeys(), model.getXySuffix());
            PointDisplayPrefs.saveLastCsvPath(file.getAbsolutePath());
            Dialogs.showInfoNotification(UI_NAME,
                    "Saved " + model.size() + " points to " + file.getName());
            updateStatus();
            return true;
        } catch (SpatialCoordinateModel.BareSourceSaveException ex) {
            return offerCloneThenSave(true);
        } catch (IOException ex) {
            Dialogs.showErrorMessage("Save As", ex);
            logger.error("Failed to save CSV", ex);
            return false;
        }
    }

    /**
     * Bare source blocks Save: prompt Clone position…, then continue Save / Save As.
     */
    private boolean offerCloneThenSave(boolean saveAs) {
        boolean ok = Dialogs.showYesNoDialog(
                "Clone position… required",
                "Bare x/y are protected and cannot be overwritten by Spatial Tools.\n"
                        + "Clone bare x/y into x_<suffix> / y_<suffix> first?");
        if (!ok) {
            return false;
        }
        if (!clonePosition()) {
            return false;
        }
        return saveAs ? saveCsvAs() : saveCsv();
    }

    private boolean saveForQuit() {
        if (model.isEmpty()) {
            return true;
        }
        if (model.hasCurrentPath()) {
            return saveCsv();
        }
        return saveCsvAs();
    }

    private void closeCsv() {
        if (model.isEmpty()) {
            return;
        }
        if (model.isDirty()) {
            switch (promptUnsavedOnQuit()) {
                case SAVE -> {
                    if (!saveForQuit()) {
                        return;
                    }
                }
                case SAVE_AS -> {
                    if (!saveCsvAs()) {
                        return;
                    }
                }
                case CANCEL -> {
                    return;
                }
                case DISCARD -> {
                    // proceed to unload
                }
            }
        }
        if (panToggle != null) {
            panToggle.setSelected(false);
        }
        setTransformMode(false);
        clearColorize();
        model.replaceDocument(
                new CsvCoordinateIO.CsvDocument(List.of(), List.of()),
                null,
                List.of());
        updateStatus();
        repaintViewer();
    }

    private void showScaleDialog() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        ImagePixelSize.Result imageSize = currentImagePixelSize();
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Scale");
        dialog.initOwner(qupath.getStage());
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setHeaderText("Scale all points about (0, 0): x′ = x × factor, y′ = y × factor");

        Label imageHint = new Label(imageSize.hint());
        imageHint.setWrapText(true);
        imageHint.setStyle("-fx-text-fill: #555;");

        TextField factorField = new TextField();
        factorField.setPromptText("e.g. 0.5");
        TextField sourceField = new TextField();
        sourceField.setPromptText("optional");
        Double last = PointDisplayPrefs.loadLastSourcePixelSizeNm();
        if (last != null) {
            sourceField.setText(Double.toString(last));
        }
        TextField imageField = new TextField();
        if (imageSize.nmPerPx() > 0) {
            imageField.setText(Double.toString(imageSize.nmPerPx()));
        }

        Runnable syncFactorFromSizes = () -> {
            Double source = parseOptionalPositive(sourceField.getText());
            Double image = parseOptionalPositive(imageField.getText());
            if (source != null && image != null) {
                double factor = LoadPixelSizeInfo.of(source, image, imageSize.fromCalibration()).xyFactor();
                factorField.setText(Double.toString(factor));
            }
        };
        sourceField.focusedProperty().addListener((obs, was, focused) -> {
            if (!focused) {
                syncFactorFromSizes.run();
            }
        });
        imageField.focusedProperty().addListener((obs, was, focused) -> {
            if (!focused) {
                syncFactorFromSizes.run();
            }
        });
        sourceField.setOnAction(e -> syncFactorFromSizes.run());
        imageField.setOnAction(e -> syncFactorFromSizes.run());

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));
        grid.add(imageHint, 0, 0, 2, 1);
        grid.add(new Label("Factor"), 0, 1);
        grid.add(factorField, 1, 1);
        grid.add(new Label("Source nm/px"), 0, 2);
        grid.add(sourceField, 1, 2);
        grid.add(new Label("Image nm/px"), 0, 3);
        grid.add(imageField, 1, 3);

        var pane = dialog.getDialogPane();
        pane.setContent(grid);
        pane.setPrefWidth(420);
        pane.getStyleClass().add("align-scale-dialog");
        var css = AlignCoordinatesPane.class.getResource("/qupath/ext/spatialtools/css/align.css");
        if (css != null) {
            pane.getStylesheets().add(css.toExternalForm());
        }
        pane.getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        var result = dialog.showAndWait();
        if (result.isEmpty() || result.get() != ButtonType.OK) {
            return;
        }
        Double factor = parseOptionalPositive(factorField.getText());
        if (factor == null) {
            Double source = parseOptionalPositive(sourceField.getText());
            Double image = parseOptionalPositive(imageField.getText());
            if (source != null && image != null) {
                factor = LoadPixelSizeInfo.of(source, image, imageSize.fromCalibration()).xyFactor();
            }
        }
        if (factor == null) {
            Dialogs.showErrorMessage("Scale", "Enter a positive factor, or source and image nm/px.");
            return;
        }
        Double sourceNm = parseOptionalPositive(sourceField.getText());
        if (sourceNm != null) {
            PointDisplayPrefs.saveLastSourcePixelSizeNm(sourceNm);
        }
        double applied = factor;
        model.applyEdit(() -> model.scaleAboutOrigin(applied));
        updateStatus();
        repaintViewer();
        hintIfOutsideImage();
    }

    private static Double parseOptionalPositive(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            double value = Double.parseDouble(text.trim());
            if (!(value > 0) || Double.isNaN(value) || Double.isInfinite(value)) {
                return null;
            }
            return value;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void showCenterDialog() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        double[] size = imageWidthHeight();
        if (size == null) {
            Dialogs.showWarningNotification(UI_NAME, "Open an image first.");
            return;
        }
        var bounds = model.getBounds();
        if (bounds == null) {
            return;
        }
        double dx = size[0] / 2.0 - bounds.getCenterX();
        double dy = size[1] / 2.0 - bounds.getCenterY();
        boolean ok = Dialogs.showYesNoDialog("Center",
                String.format(
                        "Translate all points so the cloud bounding-box center matches the image center (%.0f × %.0f).\n\ndx = %.3f, dy = %.3f",
                        size[0], size[1], dx, dy));
        if (!ok) {
            return;
        }
        model.applyEdit(() -> model.centerOnImage(size[0], size[1]));
        updateStatus();
        repaintViewer();
        hintIfOutsideImage();
    }

    private void showSearchDialog() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Search");
        dialog.initOwner(getOwnerWindow());
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setHeaderText("Search active tags (key=value or key= for empty).");

        TextField expr = new TextField(PointDisplayPrefs.loadLastSearchExpression());
        expr.setPromptText("group=A");
        VBox activeHint = activeTagValueSummary(expr);

        ToggleGroup modes = new ToggleGroup();
        SearchMode lastMode = PointDisplayPrefs.loadLastSearchMode();
        RadioButton replace = radio("select", SearchMode.REPLACE, lastMode, modes);
        RadioButton add = radio("add to selection", SearchMode.ADD, lastMode, modes);
        RadioButton remove = radio("remove from selection", SearchMode.REMOVE, lastMode, modes);
        RadioButton inSel = radio("find in selection", SearchMode.IN_SELECTION, lastMode, modes);

        VBox content = new VBox(8, expr, activeHint, replace, add, remove, inSel);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(460);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        var result = dialog.showAndWait();
        if (result.isEmpty() || result.get() != ButtonType.OK) {
            return;
        }
        SearchMode mode = SearchMode.REPLACE;
        if (modes.getSelectedToggle() != null) {
            mode = (SearchMode) modes.getSelectedToggle().getUserData();
        }
        try {
            int matches = model.applySearch(expr.getText(), mode);
            PointDisplayPrefs.saveLastSearch(expr.getText(), mode);
            updateStatus();
            repaintViewer();
            if (matches == 0) {
                Dialogs.showWarningNotification(UI_NAME, "No points matched.");
            }
        } catch (IllegalArgumentException ex) {
            Dialogs.showErrorMessage("Search", ex.getMessage());
        }
    }

    private static RadioButton radio(String label, SearchMode mode, SearchMode selected, ToggleGroup group) {
        RadioButton button = new RadioButton(label);
        button.setToggleGroup(group);
        button.setUserData(mode);
        button.setSelected(mode == selected);
        return button;
    }

    private VBox activeTagValueSummary(TextField expr) {
        VBox box = new VBox(4);
        Label title = new Label("Active tags and values");
        title.setWrapText(true);
        title.setStyle("-fx-text-fill: #555;");
        box.getChildren().add(title);
        if (model.getActiveTagKeys().isEmpty()) {
            Label none = new Label("(none)");
            none.setWrapText(true);
            none.setStyle("-fx-text-fill: #555;");
            box.getChildren().add(none);
            return box;
        }
        for (String key : model.getActiveTagKeys()) {
            box.getChildren().add(clickableValueRow(key, expr));
        }
        return box;
    }

    private FlowPane clickableValueRow(String key, TextField expr) {
        FlowPane row = new FlowPane();
        row.setHgap(0);
        row.setVgap(2);
        row.setMaxWidth(Double.MAX_VALUE);
        Label prefix = new Label(key + ": ");
        prefix.setStyle("-fx-text-fill: #555;");
        row.getChildren().add(prefix);
        List<String> values = model.distinctValuesForKey(key);
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                Label comma = new Label(", ");
                comma.setStyle("-fx-text-fill: #555;");
                row.getChildren().add(comma);
            }
            String value = values.get(i);
            String display = value == null || value.isEmpty() ? "(empty)" : value;
            Label chip = new Label(display);
            chip.setUnderline(true);
            chip.setCursor(Cursor.HAND);
            chip.setStyle("-fx-text-fill: #555;");
            String inserted = value == null ? "" : value;
            chip.setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY) {
                    expr.setText(key + "=" + inserted);
                }
            });
            row.getChildren().add(chip);
        }
        return row;
    }

    private void deleteSelection() {
        int count = model.getSelectedCount();
        if (count == 0) {
            return;
        }
        boolean ok = Dialogs.showYesNoDialog("Delete selection",
                "Delete " + count + " selected point" + (count == 1 ? "" : "s") + "? This can be undone.");
        if (!ok) {
            return;
        }
        model.applyEdit(() -> model.deleteSelected());
        updateStatus();
        repaintViewer();
    }

    private void selectInRoi() {
        if (model.isEmpty()) {
            Dialogs.showWarningNotification(UI_NAME, "Open spatial coordinates first.");
            return;
        }
        QuPathViewer viewer = qupath.getViewer();
        if (viewer == null || viewer.getHierarchy() == null) {
            Dialogs.showWarningNotification(UI_NAME, "Open an image first.");
            return;
        }
        PathObject selected = viewer.getHierarchy().getSelectionModel().getSelectedObject();
        if (selected == null || !selected.hasROI()) {
            Dialogs.showWarningNotification(UI_NAME, "Select an annotation ROI first.");
            return;
        }
        ROI roi = selected.getROI();
        Shape shape = roi.getShape();
        int count = model.selectInsideShape(shape);
        updateStatus();
        repaintViewer();
        if (count == 0) {
            Dialogs.showWarningNotification(UI_NAME, "No points found inside the selected ROI.");
        }
    }

    private void applyTranslate(int dxSign, int dySign) {
        if (model.getSelectedCount() == 0) {
            Dialogs.showWarningNotification(UI_NAME, "Select points before applying a transform.");
            return;
        }
        try {
            double step = parsePositiveField(translateStepField, "translate step");
            PointDisplayPrefs.saveTranslateStep(step);
            double dx = dxSign * step;
            double dy = dySign * step;
            model.applyEdit(() -> model.translateSelected(dx, dy));
            updateStatus();
            repaintViewer();
        } catch (IllegalArgumentException ex) {
            Dialogs.showErrorMessage(UI_NAME, ex.getMessage());
        }
    }

    private void applyRotate(int sign) {
        if (model.getSelectedCount() == 0) {
            Dialogs.showWarningNotification(UI_NAME, "Select points before applying a transform.");
            return;
        }
        try {
            double step = parsePositiveField(rotateStepField, "rotate step");
            PointDisplayPrefs.saveRotateStep(step);
            double degrees = sign * step;
            model.applyEdit(() -> model.rotateSelectedAboutCentroid(Math.toRadians(degrees)));
            updateStatus();
            repaintViewer();
        } catch (IllegalArgumentException ex) {
            Dialogs.showErrorMessage(UI_NAME, ex.getMessage());
        }
    }

    private void mirrorSelectedLeftRight() {
        if (model.getSelectedCount() == 0) {
            Dialogs.showWarningNotification(UI_NAME, "Select points before applying a transform.");
            return;
        }
        model.applyEdit(model::mirrorSelectedLeftRight);
        updateStatus();
        repaintViewer();
    }

    private static double parsePositiveField(TextField field, String name) {
        double value = parseField(field, name);
        if (value <= 0) {
            throw new IllegalArgumentException("Step must be a positive number.");
        }
        return value;
    }

    private static double parseField(TextField field, String name) {
        String text = field.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Enter a numeric value for " + name + ".");
        }
        try {
            return Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number for " + name + ": " + text);
        }
    }

    private boolean confirmDiscardIfDirty() {
        if (!model.isDirty()) {
            return true;
        }
        return Dialogs.showYesNoDialog("Unsaved changes",
                "Coordinates have unsaved edits. Discard and continue?");
    }

    private enum UnsavedChoice {
        SAVE, SAVE_AS, CANCEL, DISCARD
    }

    private UnsavedChoice promptUnsavedOnQuit() {
        ButtonType save = new ButtonType("Save", ButtonBar.ButtonData.YES);
        ButtonType saveAs = new ButtonType("Save As…", ButtonBar.ButtonData.OTHER);
        ButtonType discard = new ButtonType("Close without Saving", ButtonBar.ButtonData.NO);
        ButtonType cancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Unsaved changes");
        dialog.initOwner(qupath.getStage());
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setHeaderText("Spatial coordinates have unsaved edits.");
        dialog.setContentText("Save before closing?");
        dialog.getDialogPane().getButtonTypes().setAll(save, saveAs, discard, cancel);
        dialog.setOnShown(e -> {
            var bar = dialog.getDialogPane().lookup(".button-bar");
            if (bar instanceof ButtonBar buttonBar) {
                buttonBar.setButtonOrder(ButtonBar.BUTTON_ORDER_NONE);
            }
            var node = dialog.getDialogPane().lookupButton(save);
            if (node instanceof Button button) {
                button.setDefaultButton(true);
            }
        });
        var result = dialog.showAndWait();
        if (result.isEmpty() || result.get() == cancel) {
            return UnsavedChoice.CANCEL;
        }
        if (result.get() == save) {
            return UnsavedChoice.SAVE;
        }
        if (result.get() == saveAs) {
            return UnsavedChoice.SAVE_AS;
        }
        return UnsavedChoice.DISCARD;
    }

    private void setTransformMode(boolean enabled) {
        QuPathViewer viewer = qupath.getViewer();
        if (viewer == null) {
            return;
        }
        if (enabled) {
            viewer.getView().addEventFilter(MouseEvent.ANY, mouseListener);
            viewer.getView().addEventFilter(KeyEvent.KEY_RELEASED, mouseListener::handleKeyReleased);
        } else {
            viewer.getView().removeEventFilter(MouseEvent.ANY, mouseListener);
            viewer.getView().removeEventFilter(KeyEvent.KEY_RELEASED, mouseListener::handleKeyReleased);
            mouseListener.reset();
        }
    }

    private void setKeyboardMode(boolean enabled) {
        var stage = qupath.getStage();
        if (stage == null || stage.getScene() == null) {
            return;
        }
        var scene = stage.getScene();
        if (enabled) {
            scene.addEventFilter(KeyEvent.KEY_PRESSED, keyboardNudgeHandler);
        } else {
            scene.removeEventFilter(KeyEvent.KEY_PRESSED, keyboardNudgeHandler);
        }
    }

    private void handleKeyboardNudge(KeyEvent event) {
        if (keyboardCheck == null || !keyboardCheck.isSelected()) {
            return;
        }
        if (event.isShortcutDown() || event.isAltDown() || event.isMetaDown()) {
            return;
        }
        if (isTypingContext(event)) {
            return;
        }
        KeyCode code = event.getCode();
        switch (code) {
            case W -> applyTranslate(0, -1);
            case A -> applyTranslate(-1, 0);
            case S -> applyTranslate(0, 1);
            case D -> applyTranslate(1, 0);
            case Q -> applyRotate(-1);
            case E -> applyRotate(1);
            default -> {
                return;
            }
        }
        event.consume();
    }

    private static boolean isTypingContext(KeyEvent event) {
        javafx.scene.Node target = null;
        if (event.getTarget() instanceof javafx.scene.Node node) {
            target = node;
        }
        javafx.scene.Scene scene = event.getSource() instanceof javafx.scene.Scene s
                ? s
                : (target != null ? target.getScene() : null);
        javafx.scene.Node focus = scene != null ? scene.getFocusOwner() : target;
        for (javafx.scene.Node n = focus; n != null; n = n.getParent()) {
            if (n instanceof TextInputControl) {
                return true;
            }
        }
        return false;
    }

    private void cleanup() {
        clearColorize();
        if (nonClosedBrowserStage != null) {
            nonClosedBrowserStage.close();
        }
        if (panToggle != null) {
            panToggle.setSelected(false);
        }
        if (keyboardCheck != null) {
            keyboardCheck.setSelected(false);
        }
        setTransformMode(false);
        setKeyboardMode(false);
        QuPathViewer viewer = qupath.getViewer();
        if (viewer != null) {
            viewer.getCustomOverlayLayers().remove(overlay);
            viewer.repaint();
        }
    }

    private void updateStatus() {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(this::updateStatus);
            return;
        }
        updateToolbarActionsEnabled();
        syncColorizeWithModel();
        refreshTagTable();
        updatePathRow();
        if (statusLabel == null) {
            return;
        }
        if (model.isEmpty()) {
            statusLabel.setText("Open a CSV of spatial coordinates to begin.");
            return;
        }
        statusLabel.setText(String.format(
                "%d points | %d selected | %d active tags | xy: %s%s",
                model.size(),
                model.getSelectedCount(),
                model.getActiveTagKeys().size(),
                model.getXySuffixLabel(),
                model.isDirty() ? " | dirty" : ""
        ));
    }

    private void updatePathRow() {
        if (pathLabel == null) {
            return;
        }
        if (model.hasCurrentPath()) {
            String path = model.getCurrentPath();
            pathLabel.setText(path);
            pathLabel.setTooltip(new Tooltip(path));
        } else {
            pathLabel.setText("(no file)");
            pathLabel.setTooltip(null);
            pathLabel.setUnderline(false);
            pathLabel.setCursor(Cursor.DEFAULT);
        }
    }

    private boolean canRevealCsv() {
        if (!model.hasCurrentPath()) {
            return false;
        }
        File parent = Path.of(model.getCurrentPath()).toFile().getParentFile();
        return parent != null && parent.isDirectory();
    }

    private void revealCsvInFileManager() {
        if (!model.hasCurrentPath()) {
            return;
        }
        File file = Path.of(model.getCurrentPath()).toFile();
        File parent = file.getParentFile();
        if (parent == null || !parent.isDirectory()) {
            Dialogs.showErrorMessage(UI_NAME, "Containing folder is missing.");
            return;
        }
        try {
            if (!revealInFileManager(file, parent)) {
                Dialogs.showErrorMessage(UI_NAME, "Could not open the containing folder.");
            }
        } catch (IOException ex) {
            logger.error("Failed to reveal CSV in file manager", ex);
            Dialogs.showErrorMessage("Show in file manager", ex);
        }
    }

    /** Select {@code file} in the OS file manager when possible; otherwise open {@code parent}. */
    private static boolean revealInFileManager(File file, File parent) throws IOException {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (file.isFile()) {
            if (browseFileDirectory(file)) {
                return true;
            }
            if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", "/select,", file.getAbsolutePath()).start();
                return true;
            }
            if (os.contains("mac")) {
                new ProcessBuilder("open", "-R", file.getAbsolutePath()).start();
                return true;
            }
            if (showItemsLinux(file)) {
                return true;
            }
        }
        return openDirectory(parent);
    }

    private static boolean browseFileDirectory(File file) {
        try {
            if (!Desktop.isDesktopSupported()) {
                return false;
            }
            Desktop desktop = Desktop.getDesktop();
            if (desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR)) {
                desktop.browseFileDirectory(file);
                return true;
            }
        } catch (Exception ex) {
            logger.debug("browseFileDirectory not available", ex);
        }
        return false;
    }

    private static boolean showItemsLinux(File file) {
        try {
            new ProcessBuilder(
                    "dbus-send",
                    "--session",
                    "--dest=org.freedesktop.FileManager1",
                    "--type=method_call",
                    "/org/freedesktop/FileManager1",
                    "org.freedesktop.FileManager1.ShowItems",
                    "array:string:" + file.toURI(),
                    "string:"
            ).start();
            return true;
        } catch (IOException ex) {
            logger.debug("FileManager1 ShowItems failed", ex);
            return false;
        }
    }

    private static boolean openDirectory(File parent) throws IOException {
        if (Desktop.isDesktopSupported()) {
            Desktop desktop = Desktop.getDesktop();
            if (desktop.isSupported(Desktop.Action.OPEN)) {
                desktop.open(parent);
                return true;
            }
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            new ProcessBuilder("explorer.exe", parent.getAbsolutePath()).start();
            return true;
        }
        if (os.contains("mac")) {
            new ProcessBuilder("open", parent.getAbsolutePath()).start();
            return true;
        }
        new ProcessBuilder("xdg-open", parent.getAbsolutePath()).start();
        return true;
    }

    private void repaintViewer() {
        QuPathViewer viewer = qupath.getViewer();
        if (viewer != null) {
            viewer.repaint();
        }
    }

    private final class TransformMouseListener implements EventHandler<MouseEvent> {

        private Point2D lastImagePoint;
        private boolean rotating;
        private double lastRotateX;
        private boolean checkpointPushed;

        void reset() {
            lastImagePoint = null;
            rotating = false;
            checkpointPushed = false;
        }

        void handleKeyReleased(KeyEvent event) {
            if (event.getCode() == KeyCode.SHIFT) {
                rotating = false;
            }
        }

        @Override
        public void handle(MouseEvent event) {
            if (panToggle == null || !panToggle.isSelected() || model.isEmpty()) {
                return;
            }
            QuPathViewer viewer = qupath.getViewer();
            if (viewer == null) {
                return;
            }

            if (event.getEventType() == MouseEvent.MOUSE_PRESSED) {
                handlePressed(event, viewer);
            } else if (event.getEventType() == MouseEvent.MOUSE_DRAGGED) {
                handleDragged(event, viewer);
            } else if (event.getEventType() == MouseEvent.MOUSE_RELEASED) {
                handleReleased(event);
            }
        }

        private boolean moveAll() {
            return model.getSelectedCount() == 0;
        }

        private void handlePressed(MouseEvent event, QuPathViewer viewer) {
            lastImagePoint = viewer.componentPointToImagePoint(
                    event.getX(), event.getY(), new Point2D.Double(), false);
            rotating = event.isShiftDown();
            lastRotateX = lastImagePoint.getX();
            checkpointPushed = false;
            event.consume();
        }

        private void handleDragged(MouseEvent event, QuPathViewer viewer) {
            if (lastImagePoint == null) {
                return;
            }
            boolean all = moveAll();
            if (!checkpointPushed) {
                model.beginMutatingEdit();
                checkpointPushed = true;
            }
            Point2D current = viewer.componentPointToImagePoint(
                    event.getX(), event.getY(), new Point2D.Double(), false);

            if (event.isShiftDown() || rotating) {
                rotating = true;
                double dx = current.getX() - lastRotateX;
                double sensitivity = 0.005;
                double angle = dx * sensitivity;
                if (all) {
                    model.rotateAllAboutCentroid(angle);
                } else {
                    model.rotateSelectedAboutCentroid(angle);
                }
                lastRotateX = current.getX();
                updateStatus();
                repaintViewer();
            } else {
                double dx = current.getX() - lastImagePoint.getX();
                double dy = current.getY() - lastImagePoint.getY();
                if (all) {
                    model.translateAll(dx, dy);
                } else {
                    model.translateSelected(dx, dy);
                }
                lastImagePoint = current;
                updateStatus();
                repaintViewer();
            }
            event.consume();
        }

        private void handleReleased(MouseEvent event) {
            lastImagePoint = null;
            rotating = false;
            checkpointPushed = false;
            event.consume();
        }
    }
}
