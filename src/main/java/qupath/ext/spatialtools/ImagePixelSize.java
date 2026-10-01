package qupath.ext.spatialtools;

import qupath.lib.images.servers.ImageServer;
import qupath.lib.images.servers.PixelCalibration;

import java.awt.image.BufferedImage;

/**
 * Resolve opened-image pixel size as nm/px for Scale… helpers (not applied at Open).
 */
public final class ImagePixelSize {

    private ImagePixelSize() {
    }

    public record Result(double nmPerPx, boolean fromCalibration, String hint) {
    }

    public static Result fromServer(ImageServer<BufferedImage> server) {
        if (server == null) {
            return new Result(1.0, false,
                    "No image open — using 1 nm/px placeholder.");
        }
        PixelCalibration cal = server.getPixelCalibration();
        if (cal != null && cal.hasPixelSizeMicrons()) {
            double nm = cal.getAveragedPixelSizeMicrons() * 1000.0;
            return new Result(nm, true,
                    String.format("Opened image pixel size: %.4g nm/px (%.6g µm/px)", nm, nm / 1000.0));
        }
        return new Result(1.0, false,
                "Opened image has no calibrated pixel size — enter image nm/px if computing a scale factor.");
    }
}
