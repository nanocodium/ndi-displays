package dev.nano.ndidisplays.compat.littletiles;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The outside of a pile of boxes: faces that touch another box are left out, and what is flat and
 * connected becomes one quad. A carved block can be a thousand boxes and still have six sides.
 *
 * <p>Works on the planes the boxes themselves start and end at, not on a fixed grid, so its cost
 * follows the detail that is there.
 */
final class TileFaces {

    /** Beyond this many cells the boxes are taken as they are. */
    private static final int MAX_CELLS = 1 << 18;
    private static final float SAME = 1.0E-5F;

    private TileFaces() {
    }

    /**
     * @param own    the block's boxes, each min xyz then max xyz, 0..1
     * @param around boxes that lie against the block from outside; they hide faces but have none
     * @return quads: four corners of xyz, then the normal
     */
    static List<float[]> of(List<float[]> own, List<float[]> around) {
        List<float[]> out = new ArrayList<>();
        if (own.isEmpty()) {
            return out;
        }
        float[][] planes = {planes(own, around, 0), planes(own, around, 1), planes(own, around, 2)};
        int[] n = {planes[0].length - 1, planes[1].length - 1, planes[2].length - 1};
        if ((long) n[0] * n[1] * n[2] > MAX_CELLS) {
            for (float[] box : own) {
                for (int axis = 0; axis < 3; axis++) {
                    int u = (axis + 1) % 3;
                    int v = (axis + 2) % 3;
                    quad(out, axis, false, box[axis], box[u], box[v], box[u + 3], box[v + 3]);
                    quad(out, axis, true, box[axis + 3], box[u], box[v], box[u + 3], box[v + 3]);
                }
            }
            return out;
        }
        boolean[] solid = new boolean[n[0] * n[1] * n[2]];
        fill(solid, own, planes, n);
        fill(solid, around, planes, n);

        int[] step = {1, n[0], n[0] * n[1]};
        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3;
            int v = (axis + 2) % 3;
            boolean[] open = new boolean[n[u] * n[v]];
            for (int layer = 0; layer < n[axis]; layer++) {
                if (outside(planes[axis], layer)) {
                    continue;
                }
                for (int side = 0; side < 2; side++) {
                    int next = side == 0 ? layer - 1 : layer + 1;
                    boolean edge = next < 0 || next >= n[axis];
                    for (int j = 0; j < n[v]; j++) {
                        for (int i = 0; i < n[u]; i++) {
                            int cell = i * step[u] + j * step[v];
                            open[j * n[u] + i] = solid[cell + layer * step[axis]]
                                    && !outside(planes[u], i) && !outside(planes[v], j)
                                    && (edge || !solid[cell + next * step[axis]]);
                        }
                    }
                    merge(out, open, n[u], n[v], axis, side == 1, planes[axis][layer + side], planes[u], planes[v]);
                }
            }
        }
        return out;
    }

    private static void merge(List<float[]> out, boolean[] open, int nu, int nv, int axis, boolean positive,
                              float at, float[] us, float[] vs) {
        for (int j = 0; j < nv; j++) {
            for (int i = 0; i < nu; i++) {
                if (!open[j * nu + i]) {
                    continue;
                }
                int right = i + 1;
                while (right < nu && open[j * nu + right]) {
                    right++;
                }
                int top = j + 1;
                grow:
                while (top < nv) {
                    for (int k = i; k < right; k++) {
                        if (!open[top * nu + k]) {
                            break grow;
                        }
                    }
                    top++;
                }
                for (int row = j; row < top; row++) {
                    Arrays.fill(open, row * nu + i, row * nu + right, false);
                }
                quad(out, axis, positive, at, us[i], vs[j], us[right], vs[top]);
            }
        }
    }

    private static void quad(List<float[]> out, int axis, boolean positive, float at,
                             float u0, float v0, float u1, float v1) {
        int u = (axis + 1) % 3;
        int v = (axis + 2) % 3;
        float[] q = new float[15];
        for (int corner = 0; corner < 4; corner++) {
            q[corner * 3 + axis] = at;
            q[corner * 3 + u] = corner == 1 || corner == 2 ? u1 : u0;
            q[corner * 3 + v] = corner >= 2 ? v1 : v0;
        }
        q[12 + axis] = positive ? 1.0F : -1.0F;
        out.add(q);
    }

    private static boolean outside(float[] planes, int cell) {
        return planes[cell] < -SAME || planes[cell + 1] > 1.0F + SAME;
    }

    private static float[] planes(List<float[]> own, List<float[]> around, int axis) {
        float[] all = new float[(own.size() + around.size()) * 2];
        int n = 0;
        for (List<float[]> boxes : List.of(own, around)) {
            for (float[] box : boxes) {
                all[n++] = box[axis];
                all[n++] = box[axis + 3];
            }
        }
        Arrays.sort(all);
        int kept = 1;
        for (int i = 1; i < n; i++) {
            if (all[i] - all[kept - 1] > SAME) {
                all[kept++] = all[i];
            }
        }
        return Arrays.copyOf(all, kept);
    }

    private static void fill(boolean[] solid, List<float[]> boxes, float[][] planes, int[] n) {
        for (float[] box : boxes) {
            int x0 = index(planes[0], box[0]);
            int x1 = index(planes[0], box[3]);
            for (int z = index(planes[2], box[2]), z1 = index(planes[2], box[5]); z < z1; z++) {
                for (int y = index(planes[1], box[1]), y1 = index(planes[1], box[4]); y < y1; y++) {
                    int row = (z * n[1] + y) * n[0];
                    Arrays.fill(solid, row + x0, row + x1, true);
                }
            }
        }
    }

    private static int index(float[] planes, float at) {
        int i = Arrays.binarySearch(planes, at);
        if (i >= 0) {
            return i;
        }
        int after = -i - 1;
        return after > 0 && (after == planes.length || at - planes[after - 1] <= planes[after] - at) ? after - 1 : after;
    }
}
