package dev.nano.ndidisplays.block;

/**
 * The outline of an arched screen, flat in its own plane: x runs to the viewer's right from the
 * middle of the arch, y up from the line through the two feet of the arc.
 *
 * <p>The arc is the circle through both feet that rises {@code rise} in the middle, which is how
 * Concert Stage bends its roof trusses. The band follows it, half its height to either side; filled,
 * the screen keeps the top edge of the band and goes straight down to a level bottom edge.
 */
public record ArchShape(double span, double rise, double height, boolean filled) {

    /** One cut through the screen: its top and bottom point, and where in the picture they are. */
    public record Cut(double topX, double topY, double bottomX, double bottomY, float u, float topV, float bottomV) {
    }

    private static final double STEP_DEGREES = 2.5;

    public ArchShape {
        // more than a half circle would lean out over its own feet
        rise = Math.min(rise, span / 2);
    }

    /** Radius of the middle of the band. */
    public double radius() {
        double c = span / 2;
        return (c * c + rise * rise) / (2 * rise);
    }

    private double halfAngle() {
        return Math.asin(Math.min(1, span / 2 / radius()));
    }

    /** Size of the picture surface: along the band and across it, or the box round the filled shape. */
    public double pictureWidth() {
        return filled ? span : 2 * halfAngle() * radius();
    }

    public double pictureHeight() {
        return filled ? rise + height : height;
    }

    public int segments() {
        return Math.max(8, (int) Math.ceil(Math.toDegrees(2 * halfAngle()) / STEP_DEGREES));
    }

    /** The cut at {@code t}, 0 at the viewer's left end and 1 at the right. */
    public Cut cut(double t) {
        double r = radius();
        double centre = rise - r;
        double angle = (2 * t - 1) * halfAngle();
        double outer = r + height / 2;
        if (!filled) {
            double inner = Math.max(0.05, r - height / 2);
            return new Cut(outer * Math.sin(angle), centre + outer * Math.cos(angle),
                    inner * Math.sin(angle), centre + inner * Math.cos(angle), (float) t, 0, 1);
        }
        double x = r * Math.sin(angle);
        double top = centre + Math.sqrt(Math.max(0, outer * outer - x * x));
        return new Cut(x, top, x, -height / 2, (float) (x / span + 0.5),
                (float) ((rise + height / 2 - top) / (rise + height)), 1);
    }
}
