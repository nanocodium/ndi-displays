package dev.nano.ndidisplays.client.render;

import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import javax.annotation.Nullable;

/**
 * Lines a projector up by itself, the way a classroom projector's screen fit does: finds the screen it
 * points at, or else the flat wall, and works out the aim, zoom and corrections that put the corners
 * of the picture on the corners of it.
 */
public final class AutoFit {

    /** How far away a screen or wall is looked for, and how far off the aim a screen may be. */
    private static final double REACH = 128.0;
    private static final double WIDEST = Math.cos(Math.toRadians(80.0));
    /** Corners of the picture in the order of the target's: from lower left, as seen from the front. */
    private static final double[][] FRAME = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
    private static final double[] LEAST = {-1.0E6, -85.0, Math.log(ProjectorBlockEntity.MIN_FOV), Math.log(0.4),
            -ProjectorBlockEntity.MAX_KEYSTONE, -ProjectorBlockEntity.MAX_KEYSTONE,
            -ProjectorBlockEntity.MAX_SHIFT, -ProjectorBlockEntity.MAX_SHIFT};
    private static final double[] MOST = {1.0E6, 85.0, Math.log(ProjectorBlockEntity.MAX_FOV), Math.log(4.0),
            ProjectorBlockEntity.MAX_KEYSTONE, ProjectorBlockEntity.MAX_KEYSTONE,
            ProjectorBlockEntity.MAX_SHIFT, ProjectorBlockEntity.MAX_SHIFT};
    /** What one unit of each value is worth while solving. */
    private static final double[] SCALE = {20.0, 20.0, 0.5, 0.5, 0.3, 0.3, 0.5, 0.5};

    /** @param error the furthest any corner is off, as a part of the picture's size */
    public record Fit(float yaw, float pitch, float fov, float aspect, float near, float far, float keystoneH,
                      float keystoneV, float shiftH, float shiftV, double error, boolean onScreen) {
    }

    private AutoFit() {
    }

    /** @return null when there is nothing to fit to in front of the lens */
    @Nullable
    public static Fit find(ProjectorBlockEntity be) {
        Level level = be.getLevel();
        if (level == null) {
            return null;
        }
        Vec3[] target = screen(be, level);
        boolean onScreen = target != null;
        if (target == null) {
            target = wall(be, level);
        }
        return target == null ? null : solve(be, target, onScreen);
    }

    // ------------------------------------------------------------------ what to fit to

    private static Vec3 lens(ProjectorBlockEntity be) {
        return Vec3.atLowerCornerOf(be.getBlockPos()).add(be.lens());
    }

    private static BlockHitResult ray(ProjectorBlockEntity be, Level level, Vec3 dir, double length) {
        Vec3 from = lens(be);
        // from outside its own block, whichever way that is
        double clear = Math.min(length, 1.8);
        BlockHitResult hit = level.clip(new ClipContext(from, from.add(dir.scale(length)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        if (hit.getType() != HitResult.Type.MISS && hit.getBlockPos().equals(be.getBlockPos())) {
            Vec3 out = from;
            for (double at = 0.0; at < clear && BlockPos.containing(out).equals(be.getBlockPos()); at += 0.05) {
                out = from.add(dir.scale(at));
            }
            hit = level.clip(new ClipContext(out, from.add(dir.scale(length)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        }
        return hit;
    }

    /** The screen nearest to the middle of the light, let all the way down whether or not it is by now. */
    @Nullable
    private static Vec3[] screen(ProjectorBlockEntity be, Level level) {
        Vec3 lens = lens(be);
        Vec3[] best = null;
        double nearest = WIDEST;
        for (ProjectionScreenBlockEntity screen : ProjectionScreenBlockEntity.inClientLevel(level)) {
            Vec3[] white = screen.whiteCorners(screen.travel(), 0.0);
            if (white == null) {
                continue;
            }
            Vec3 middle = white[0].add(white[2]).scale(0.5);
            Vec3 to = middle.subtract(lens);
            double distance = to.length();
            Vec3 way = to.scale(1.0 / Math.max(distance, 1.0E-4));
            double straight = way.dot(be.aim());
            if (distance > REACH || distance < 0.5 || straight <= nearest
                    || way.dot(Vec3.atLowerCornerOf(screen.facing().getNormal())) > -0.17
                    || ray(be, level, way, distance - 0.3).getType() != HitResult.Type.MISS) {
                continue; // too far, from behind, edge on, or in another room
            }
            nearest = straight;
            best = white;
        }
        return best;
    }

    /** As much of the picture as there is flat wall for, around the point the lens looks at. */
    @Nullable
    private static Vec3[] wall(ProjectorBlockEntity be, Level level) {
        BlockHitResult hit = ray(be, level, be.aim(), REACH);
        if (hit.getType() == HitResult.Type.MISS) {
            return null;
        }
        Direction face = hit.getDirection();
        Direction up = Direction.UP;
        if (face.getAxis() == Direction.Axis.Y) {
            Direction heading = Direction.fromYRot(be.getYaw());
            up = face == Direction.UP ? heading : heading.getOpposite();
        }
        Vec3 n = Vec3.atLowerCornerOf(face.getNormal());
        Vec3 u = Vec3.atLowerCornerOf(up.getNormal());
        Vec3 r = n.scale(-1.0).cross(u);
        Direction right = Direction.getNearest(r.x, r.y, r.z);

        double distance = hit.getLocation().distanceTo(lens(be));
        double high = Math.min(48.0, Math.max(0.5, 2.0 * distance * Math.tan(Math.toRadians(be.getFov() * 0.5))));
        double wide = Math.min(64.0, high * be.getAspect());
        high = wide / be.getAspect();

        // from the block that was hit outwards, side by side, for as long as the wall goes on
        int[] cells = {0, 0, 0, 0}; // left, right, down, up
        int[] most = {Mth.ceil(wide), Mth.ceil(wide), Mth.ceil(high), Mth.ceil(high)};
        if (!flat(level, hit.getBlockPos(), face)) {
            return null;
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (int side = 0; side < 4; side++) {
                if (cells[side] >= most[side]) {
                    continue;
                }
                int next = cells[side] + 1;
                boolean across = side < 2;
                boolean whole = true;
                for (int i = across ? -cells[2] : -cells[0]; whole && i <= (across ? cells[3] : cells[1]); i++) {
                    int x = across ? (side == 0 ? -next : next) : i;
                    int y = across ? i : (side == 2 ? -next : next);
                    whole = flat(level, hit.getBlockPos().relative(right, x).relative(up, y), face);
                }
                if (whole) {
                    cells[side] = next;
                    grew = true;
                }
            }
        }
        Vec3 inBlock = hit.getLocation().subtract(Vec3.atCenterOf(hit.getBlockPos()));
        double x = inBlock.dot(r);
        double y = inBlock.dot(u);
        double left = -cells[0] - 0.5 - x;
        double rightmost = cells[1] + 0.5 - x;
        double bottom = -cells[2] - 0.5 - y;
        double top = cells[3] + 0.5 - y;
        double w = Math.min(wide, Math.min(rightmost - left, (top - bottom) * be.getAspect()));
        double h = w / be.getAspect();
        Vec3 middle = hit.getLocation().add(r.scale(Mth.clamp(0.0, left + w / 2, rightmost - w / 2)))
                .add(u.scale(Mth.clamp(0.0, bottom + h / 2, top - h / 2)));
        Vec3 a = r.scale(w / 2);
        Vec3 b = u.scale(h / 2);
        return new Vec3[]{middle.subtract(a).subtract(b), middle.add(a).subtract(b), middle.add(a).add(b),
                middle.subtract(a).add(b)};
    }

    private static boolean flat(Level level, BlockPos pos, Direction face) {
        BlockPos front = pos.relative(face);
        return level.getBlockState(pos).isFaceSturdy(level, pos, face)
                && level.getBlockState(front).getCollisionShape(level, front).isEmpty();
    }

    // ------------------------------------------------------------------ lining up

    private static Fit solve(ProjectorBlockEntity be, Vec3[] target, boolean onScreen) {
        ProjectorBlockEntity trial = new ProjectorBlockEntity(be.getBlockPos(), be.getBlockState());
        trial.setPole(be.getPole());
        Vec3 middle = target[0].add(target[2]).scale(0.5);
        double aspect = target[0].distanceTo(target[1]) / Math.max(1.0E-3, target[1].distanceTo(target[2]));
        Vec3 to = middle.subtract(Vec3.atLowerCornerOf(be.getBlockPos()).add(0.5, be.axle(), 0.5));
        double yaw = Math.toDegrees(Math.atan2(-to.x, to.z));
        double pitch = Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        double fov = Math.log(Mth.clamp(2.0 * Math.toDegrees(Math.atan(
                target[1].distanceTo(target[2]) / 2 / Math.max(0.1, to.length()))), 10.0, 120.0));
        Vec3 into = target[1].subtract(target[0]).cross(target[2].subtract(target[1])).scale(-1.0).normalize();
        double square = Math.abs(into.y) > 0.9 ? yaw : Math.toDegrees(Math.atan2(-into.x, into.z));

        // Two ways to do it: aimed at the middle and keystoned, or square to the surface and shifted.
        double[][] starts = {{yaw, pitch, fov, Math.log(Mth.clamp(aspect, 0.4, 4.0)), 0, 0, 0, 0},
                {square, 0, fov, Math.log(Mth.clamp(aspect, 0.4, 4.0)), 0, 0, 0, 0}};
        double[] best = null;
        double error = Double.MAX_VALUE;
        for (double[] start : starts) {
            double[] p = descend(trial, target, start);
            set(trial, p);
            double off = error(trial, target);
            if (best == null || off < error - 0.002) {
                best = p;
                error = off;
            }
        }
        set(trial, best);
        double closest = Double.MAX_VALUE;
        double furthest = 0.0;
        for (Vec3 corner : target) {
            double depth = corner.subtract(lens(trial)).dot(trial.aim());
            closest = Math.min(closest, depth);
            furthest = Math.max(furthest, depth);
        }
        return new Fit(trial.getYaw(), trial.getPitch(), trial.getFov(), trial.getAspect(),
                (float) Mth.clamp(closest * 0.7, ProjectorBlockEntity.MIN_NEAR, be.getNear()),
                (float) Math.max(be.getFar(), Math.ceil(furthest + 2.0)), trial.getKeystoneH(), trial.getKeystoneV(),
                trial.getShiftH(), trial.getShiftV(), error, onScreen);
    }

    private static void set(ProjectorBlockEntity be, double[] p) {
        be.applyConfig("", 0, (float) p[0], (float) p[1], (float) Math.exp(p[2]), (float) Math.exp(p[3]), 1.0F, 64.0F,
                (float) p[4], (float) p[5], (float) p[6], (float) p[7], 1.0F, 0.0F, true, false);
    }

    /** How far the picture's corners are from the target's, as a part of the picture's size. */
    public static double error(ProjectorBlockEntity be, Vec3[] target) {
        double worst = 0.0;
        double[] off = offsets(be, target);
        for (int i = 0; i < 8; i += 2) {
            worst = Math.max(worst, Math.hypot(off[i], off[i + 1]) / 2.0);
        }
        return worst;
    }

    private static double[] offsets(ProjectorBlockEntity be, Vec3[] target) {
        Vec3 origin = Vec3.atLowerCornerOf(be.getBlockPos());
        Matrix4f m = ProjectorRenderer.projectorMatrix(be, be.lens());
        double[] out = new double[8];
        for (int i = 0; i < 4; i++) {
            Vec3 c = target[i].subtract(origin);
            Vector4f v = m.transform(new Vector4f((float) c.x, (float) c.y, (float) c.z, 1.0F));
            double w = Math.max(v.w, 0.05);
            out[i * 2] = v.x / w - FRAME[i][0];
            out[i * 2 + 1] = v.y / w - FRAME[i][1];
        }
        return out;
    }

    /** Damped least squares. The lens moves as the head turns, so there is no formula to put it in. */
    private static double[] descend(ProjectorBlockEntity be, Vec3[] target, double[] start) {
        double[] p = start.clone();
        double damping = 1.0E-2;
        double[] r = residuals(be, target, p, start, 0);
        for (int round = 0; round < 80; round++) {
            r = residuals(be, target, p, start, round);
            double[][] jacobian = new double[8][];
            for (int k = 0; k < 8; k++) {
                double step = p[k] + 0.002 * SCALE[k] > MOST[k] ? -0.002 : 0.002;
                double[] q = p.clone();
                q[k] += step * SCALE[k];
                double[] s = residuals(be, target, q, start, round);
                for (int i = 0; i < s.length; i++) {
                    s[i] = (s[i] - r[i]) / step;
                }
                jacobian[k] = s;
            }
            boolean better = false;
            for (int attempt = 0; attempt < 8 && !better; attempt++) {
                double[] move = step(jacobian, r, damping);
                double[] q = p.clone();
                for (int k = 0; k < 8; k++) {
                    q[k] = Mth.clamp(p[k] + Mth.clamp(move[k], -1.0, 1.0) * SCALE[k], LEAST[k], MOST[k]);
                }
                if (sum(residuals(be, target, q, start, round)) < sum(r)) {
                    p = q;
                    better = true;
                    damping = Math.max(damping * 0.3, 1.0E-7);
                } else {
                    damping *= 5.0;
                }
            }
            if (!better) {
                if (round > 40) {
                    break;
                }
                damping = 1.0E-2;
            }
        }
        return p;
    }

    /** The corners, and a slight wish, fading out, to correct no more than it takes. */
    private static double[] residuals(ProjectorBlockEntity be, Vec3[] target, double[] p, double[] start, int round) {
        set(be, p);
        double wish = Math.max(0.05 * Math.pow(0.8, round), 5.0E-4);
        double[] out = java.util.Arrays.copyOf(offsets(be, target), 13);
        out[8] = wish * (p[3] - start[3]);
        for (int i = 0; i < 4; i++) {
            out[9 + i] = wish * p[4 + i];
        }
        return out;
    }

    private static double sum(double[] r) {
        double sum = 0.0;
        for (double v : r) {
            sum += v * v;
        }
        return sum;
    }

    private static double[] step(double[][] jacobian, double[] r, double damping) {
        double[][] a = new double[8][9];
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 8; j++) {
                for (int k = 0; k < r.length; k++) {
                    a[i][j] += jacobian[i][k] * jacobian[j][k];
                }
            }
            for (int k = 0; k < r.length; k++) {
                a[i][8] -= jacobian[i][k] * r[k];
            }
            a[i][i] += damping * (a[i][i] + 1.0E-3);
        }
        for (int c = 0; c < 8; c++) {
            int pivot = c;
            for (int i = c + 1; i < 8; i++) {
                if (Math.abs(a[i][c]) > Math.abs(a[pivot][c])) {
                    pivot = i;
                }
            }
            double[] swap = a[c];
            a[c] = a[pivot];
            a[pivot] = swap;
            for (int i = 0; i < 8; i++) {
                if (i != c && Math.abs(a[c][c]) > 1.0E-14) {
                    double f = a[i][c] / a[c][c];
                    for (int j = c; j < 9; j++) {
                        a[i][j] -= f * a[c][j];
                    }
                }
            }
        }
        double[] out = new double[8];
        for (int i = 0; i < 8; i++) {
            out[i] = Math.abs(a[i][i]) > 1.0E-14 ? a[i][8] / a[i][i] : 0.0;
        }
        return out;
    }
}
