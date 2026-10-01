package qupath.ext.spatialtools;

/**
 * Pixel-size helper for the Scale… dialog ({@code factor = sourceNm/px ÷ imageNm/px}).
 *
 * <p>Not stored on the document. Open loads CSV coordinates verbatim.
 */
public record LoadPixelSizeInfo(
        Double sourcePixelSizeNmSpecified,
        double sourcePixelSizeNmEffective,
        double imagePixelSizeNm,
        double xyFactor,
        boolean imageCalibrationUsed
) {
    public static LoadPixelSizeInfo identity(double imagePixelSizeNm, boolean fromCalibration) {
        double img = imagePixelSizeNm > 0 ? imagePixelSizeNm : 1.0;
        return new LoadPixelSizeInfo(null, img, img, 1.0, fromCalibration);
    }

    public static LoadPixelSizeInfo of(Double sourcePixelSizeNmOrNull, double imagePixelSizeNm,
                                       boolean fromCalibration) {
        double img = imagePixelSizeNm > 0 ? imagePixelSizeNm : 1.0;
        if (sourcePixelSizeNmOrNull == null || !(sourcePixelSizeNmOrNull > 0)) {
            return identity(img, fromCalibration);
        }
        double source = sourcePixelSizeNmOrNull;
        return new LoadPixelSizeInfo(source, source, img, source / img, fromCalibration);
    }

    public String summary() {
        String src = sourcePixelSizeNmSpecified == null
                ? String.format("%.4g nm/px (omitted → image)", sourcePixelSizeNmEffective)
                : String.format("%.4g nm/px", sourcePixelSizeNmSpecified);
        return String.format("source pixel size %s → image %.4g nm/px | ×%.6g",
                src, imagePixelSizeNm, xyFactor);
    }
}
