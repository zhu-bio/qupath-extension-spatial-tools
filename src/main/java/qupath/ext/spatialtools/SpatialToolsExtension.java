package qupath.ext.spatialtools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qupath.ext.spatialtools.gui.AlignCoordinatesCommand;
import qupath.lib.common.Version;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.gui.actions.ActionTools;
import qupath.lib.gui.extensions.QuPathExtension;
import qupath.lib.gui.tools.MenuTools;

/**
 * QuPath extension entry point for spatial toolsment.
 */
public class SpatialToolsExtension implements QuPathExtension {

    private static final Logger logger = LoggerFactory.getLogger(SpatialToolsExtension.class);
    private static final Version MINIMUM_VERSION = Version.parse("0.7.0");
    private static boolean installed = false;

    @Override
    public void installExtension(QuPathGUI qupath) {
        if (installed || !checkCompatibility()) {
            return;
        }
        try {
            var action = ActionTools.createAction(AlignCoordinatesCommand.get(qupath), "Spatial Tools");
            MenuTools.addMenuItems(qupath.getMenu("Extensions", true), action);
            installed = true;
        } catch (Throwable t) {
            logger.error("Unable to install spatial tools extension", t);
        }
    }

    private static boolean checkCompatibility() {
        try {
            if (MINIMUM_VERSION.compareTo(QuPathGUI.getVersion()) <= 0) {
                return true;
            }
        } catch (Exception e) {
            logger.debug("Version check failed: {}", e.getMessage(), e);
        }
        logger.warn("Spatial tools extension requires QuPath {} or later", MINIMUM_VERSION);
        return false;
    }

    @Override
    public String getName() {
        return "Spatial Tools";
    }

    @Override
    public String getDescription() {
        return "Rigid alignment of external spatial coordinatess on whole slide images.";
    }

    @Override
    public Version getQuPathVersion() {
        return QuPathExtension.super.getQuPathVersion();
    }
}
