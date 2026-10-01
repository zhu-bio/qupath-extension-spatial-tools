# QuPath Spatial Tools

Toolkit for bridging **spatial omics coordinates** (centroids, spots, …) and histology WSIs in QuPath 0.7.

![QuPath Spatial Tools screenshot](spatial_tools.png)

Current tools:

- **Coordinate overlay & alignment** — open CSV `(x,y)` plus every other column as attributes; choose which `x_*`/`y_*` pair drives live positions; LOD overlay; select by ROI or tag search; rigid translate/rotate; undo/redo; Scale… / Center…; **tags panel**; set / auto-assign tags from histology annotations; background annotation-tag assignment with progress for large datasets, with a warning and skip option for non-closed annotations; Save / Save As the working CSV (bare `x`/`y` protected)

Planned (see project north star):

- Classify tissue on histology (QuPath pixel classification)
- Assign nearest/majority class to each centroid/spot
- Export labeled tables (`sub_structure_label`, …)

## Build

```bash
./gradlew build
```

## Install

Download the [latest 0.1.0 SNAPSHOT JAR](https://github.com/zhu-bio/qupath-extension-spatial-tools/releases/download/0.1.0/qupath-extension-spatial-tools-0.1.0-SNAPSHOT.jar), or build it locally with `./gradlew build`.

Copy `build/libs/qupath-extension-spatial-tools-*.jar` to your QuPath extensions folder, e.g.:

- `~/QuPath/v0.7/extensions/`

Restart QuPath → **Extensions → Spatial Tools** (opens as a **Spatial** tab in the analysis pane beside the viewer; right-click the tab → **Undock tab** for a floating window).

## CSV format

Input requires bare `x`, `y` (aliases `X`/`Y`). **Every other column is kept** on every point (blank cells become empty strings). Names such as `id` or `group` are ordinary attributes, not special fields.

Optional aligned frames for other images live as matching pairs `x_<suffix>` / `y_<suffix>` (e.g. `x_he`/`y_he`, `x_masson`/`y_masson`). Those stay as attributes until you select them as the live XY source.

Open loads coordinates **verbatim** — no auto-scale, no auto-center. There is no `x_original` / `y_original`, no plugin row id, and no sidecar `*.meta.json` / `*.json`.

If some points lie outside the opened image, Spatial Tools **hints** that you may want **Center…**. It never moves points on Open.

## XY position source

Live overlay / Scale / Center / ROI / assign always use a **suffix pair** (`x_he`/`y_he`, …). Bare `x`/`y` are protected originals and are **never** selectable as the live source.

On Open (after tags):

- **Only bare** → must **Clone position…** (pick a suffix); Cancel aborts Open. Status becomes `xy: <suffix>`.
- **Exactly one suffix** → auto-select it (no dialog). Reselect stays unavailable.
- **Two or more suffixes** → prefs restore a valid non-bare suffix, or a suffix-only picker; Cancel aborts Open.

Java prefs remember the last chosen **suffix** (same header fingerprint as tags). Stored bare/`""` is ignored.

**Clone position…** (☰) always copies **frozen bare** `x`/`y` into `x_<suffix>` / `y_<suffix>` (create or overwrite after confirm), switches the live source to that suffix, marks dirty, and does **not** write the file by itself.

**Reselect XY source…** is available only when there are **≥ 2** suffix pairs. It flushes the current suffix, loads the chosen pair for rendering, and **clears undo/redo** (new edit context). It does not clear the dirty flag by itself.

Live transforms always update the **current** suffix columns immediately (not only on Save), so switching sources keeps each frame’s edits.

Typical multi-image flow:

1. Open the device CSV (bare only) → **Clone position…** → `he`. Status: `xy: he`.
2. Scale / Center / Pan on the HE slide, then **Save** (updates `x_he`/`y_he`; bare `x`/`y` unchanged).
3. ☰ **Clone position…** → `masson` (copies bare again), align on Masson, **Save**.
4. Later, with both suffixes present, ☰ **Reselect XY source…** to switch rendering between `he` and `masson`.

Discovered pair columns are not suggested as tags, cannot be added as new tag keys, and cannot be deleted via **Delete key**.

## Active tags (Java prefs)

A subset of attribute columns is **active** for search and the tags panel. That subset is stored in Java user prefs, not next to the CSV:

- Node: `qupath/ext/spatialtools` (Linux: `~/.java/.userPrefs/qupath/ext/spatialtools/`)
- Lookup key: fingerprint of the **sorted** non-`x`/`y` column names
- Written immediately after the Open tag dialog, ☰ **Reselect tag columns…**, **Add key**, and **Delete key**

On Open: if prefs already have a valid subset for this header set, the tag dialog is skipped. Otherwise a spreadsheet-style picker appears: checkbox + column name in the header row, plus the first 5 data rows as a preview, then `...` when more rows exist (cancel aborts Open; the document is unchanged). Unchecking a column does **not** drop it from points or from Save.

☰ **Reselect tag columns…** changes the active set only (not a dirty document edit).

## Workflow

1. Open the target WSI.
2. Toolbar **Open** → choose `data.csv`. Tag-column dialog only if prefs miss; then XY: force Clone if only bare, auto one suffix, or suffix dialog/prefs when 2+.
3. If the cloud is in a different pixel size, ☰ **Scale…**. If it sits off the slide, ☰ **Center…**. Both are undoable.
4. Overlay appears. Status bar: CSV path on the top row (trailing text if the pane is narrow; click to show in the file manager); below that `N points | S selected | K active tags | xy: <suffix>` (and `dirty` when the CSV has unsaved edits).
5. Draw / select an annotation ROI → **Select ROI**, or **Search** (`key=value` on active tags).
6. Enable toolbar **Pan** (toggle): drag to translate selected points, or **all** points if none are selected; **Shift+drag** to rotate. Or use the translate/rotate step controls; the mirror button flips selected points left-to-right about their bounding-box center.
7. **Delete** removes the selection (survivors keep attribute columns such as `id`; undo restores deleted points).
8. **Tags** table (below transform): add a key such as `tissue_class`, edit values on the selection, **Colorize** to paint by tag value, or **Assign Tags from Annotations…**.
9. Toolbar **Save** / **Save As** sync live geometry into the current suffix columns and write the CSV (bare `x`/`y` stay at the Open snapshot).
There is no Commit, no group Reselect/Revert, no session folder, and no green “committed” styling.

Closing QuPath (window **X**) while Spatial is open with unsaved CSV edits prompts **Save** (default), **Save As…**, **Cancel**, or **Close without Saving**. Cancel or a failed/aborted Save / Save As leaves QuPath open. If there is no current path, Save runs Save As.

**Toolbar**

- **Open** — choose CSV (remembers its own CSV folder). Tag dialog only when prefs miss this header fingerprint; XY: Clone if only bare, auto if one suffix, dialog/prefs if 2+.
- **Save** — write the current path; disabled until a path exists; requires a non-bare XY source.
- **Save As** — choose a new CSV, set current path; starts from the remembered CSV folder.
- **Close CSV** — unload the current CSV and return to initial empty state. If unsaved edits exist, prompts Save / Save As… / Close without Saving / Cancel (same flow as quitting QuPath). Disabled when no document is loaded.
- **Pan** — pressed = drag-move points (selected, or all if no selection).
- **Undo** / **Redo** — gray when empty. Redo is discarded after a new mutating edit.
- **Colormap** (paint brush) — shown only while Colorize is on; opens/closes the floating value legend. Tooltip is the active key.
- **Info** — path, columns, active tags, XY source, bounds.
- **☰ Menu** (last) — Settings / Scale… / Center… / Rotate points 180° / Reselect tag columns… / Reselect XY source… / Clone position… / Import objects… / Assign Tags from Annotations… / Browse Non-Closed Annotations….

**Menu (☰)**

- **Settings…** — unselected and selected marker colors (selected defaults to yellow; reserved for selection highlight and excluded from Colorize palettes), on-screen size, **Downsampling for display** (on by default) plus LOD scale (0.01–8; higher = fewer points). Uncheck to draw every in-view point. Applies and saves to user prefs live.
- **Scale…** — factor, or source/image nm/px helpers (image nm/px prefilled as a hint). `x' = x × factor`, `y' = y × factor` about `(0, 0)`. Undoable. Default: all points.
- **Center…** — translate so the cloud bbox center matches the image center `(width/2, height/2)`. Undoable.
- **Rotate points 180°** — rotate the **entire point cloud** 180° about the center of its axis-aligned bounding box. Undoable.
- **Reselect tag columns…** — same picker as Open (checkbox header + first 5 sample rows, then `...` if more); writes prefs immediately; does not delete column data.
- **Reselect XY source…** — switch live rendering among suffix pairs (flushes outgoing suffix, clears undo/redo; does not clear dirty by itself). Requires ≥ 2 suffix pairs; otherwise shows a notice to use **Clone position…**. Prefills the current source.
- **Clone position…** — prompt for a non-empty suffix (`[A-Za-z0-9_]+`); confirm before overwriting an existing pair; flushes the current suffix, copies **frozen bare** `x`/`y` into the new columns, switches source, clears undo/redo, marks dirty; does not write the file alone.- **Import objects…** — imports annotation/detection objects from `.qpdata`, `.geojson`/`.json`, or `.zip`, using QuPath's standard import behavior; remembers its own folder separately from CSV open/save.- **Assign Tags from Annotations…** — choose a key; value from **PathClass** (fallback: annotation name) or from the annotation name. Scope: selected vs all annotations. Overlapping ROIs: **last annotation wins** (iteration / document order). Points outside all chosen annotations are unchanged. Non-closed annotations are counted first; you can continue with them skipped or cancel. One undo checkpoint.
- **Browse Non-Closed Annotations…** — opens a floating browser window listing non-closed annotations on the current image. Use **First / Prev / Next / Last** to jump between them; the current annotation is selected and centered in the viewer while the window stays open so you can delete or redraw annotations elsewhere in the UI.

**Search** — expression v1 `key=value` or `key=` (empty). Keys must be **active** tags. Modes: select / add to selection / remove from selection / find in selection. Last expression and mode are remembered in prefs.

## Tags panel

Shows **active** tag keys for the **current point selection** (empty selection → no values). Columns: **Key** | **Value** | Colorize.

- Shared value if every selected point agrees; `<different>` if they conflict. Editing a conflict writes the new value to **all** selected points. **Clear** writes `""`.
- **Colorize** / **Decolor** — paints unselected overlay points by distinct values of that key (one key at a time). Selected points always keep Settings **Selected color**; the colormap never uses that color. Colorize is display-only (not undoable, not saved in prefs); it clears on Close / Open, or when the key is deleted or deactivated. While colorize is on, a paint-brush toolbar button (tooltip = key) opens a floating legend titled `Colorize: <key>` (color swatch ↔ value; multi-column when many values). Closing the legend does not turn colorize off.
- **Add key** — prompt for a name; reject blank, reserved `x`/`y`, coord-pair-looking `x_*`/`y_*` names, and duplicates. Appends to attributes (and to active tags); every point gets `""`. Next Save writes the new CSV column. Java prefs for the new active set are written immediately.
- **Delete key** — confirm; drops the column from **attributes** on all points (data gone on next Save). Not the same as Reselect, which only deactivates a key. Coordinate pair columns cannot be deleted here.

All tag mutations use the same undo/redo stack as transforms. Undo restores schema and values; a new edit after undo discards redo.

## Single document

The Spatial **tab** (or undocked window) keeps **one** attached CSV (one model + one overlay). Open / scripting `AlignCoordinatesCommand.get(qupath).loadCsv(path)` (optional active-keys argument) replace that document. Do not add a second overlay from scripts. Load is verbatim; Scale is a later, undoable edit.

## Scripting

```groovy
AlignCoordinatesCommand.get(qupath).loadCsv(Path.of("/path/to/data.csv"))
// optional active tag keys:
AlignCoordinatesCommand.get(qupath).loadCsv(Path.of("/path/to/data.csv"), ["group", "sample"])
```

No nm/px conversion at load. Opening a previously saved working file is the same Open path. Scripted load restores a prefs XY suffix when resolvable, otherwise the sole/first suffix pair; bare-only CSVs stay without a writable source until **Clone position…** in the UI.

Old session folders are not migrated. You may **Open** an old `points.csv`; `committed` is kept as a column but is not suggested as an active tag.
