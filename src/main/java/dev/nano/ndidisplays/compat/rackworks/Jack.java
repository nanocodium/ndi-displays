package dev.nano.ndidisplays.compat.rackworks;

import java.util.ArrayList;
import java.util.List;

/**
 * An SDI socket on one of our models: where it is in the block (the way the block state's model is
 * exported, front to the north), how far it stands out, and whether it looks south or north.
 *
 * @param number what is printed by it, from 1
 */
public record Jack(boolean out, int number, double x, double y, double z, double depth, boolean south) {

    String id() {
        return (out ? "out" : "in") + number;
    }

    /** Places in sixteenths of a block, as the model scripts have them. */
    public static Jack in(int number, double x, double y, double z, double depth) {
        return new Jack(false, number, x / 16, y / 16, z / 16, depth / 16, true);
    }

    public static Jack out(int number, double x, double y, double z, double depth) {
        return new Jack(true, number, x / 16, y / 16, z / 16, depth / 16, true);
    }

    /** For the camera models: centimetres from the middle of the block, {@code z} towards the lens. */
    public static Jack camera(double x, double y, double z, double depth) {
        return new Jack(true, 1, 0.5 - x / 100, y / 100, 0.5 - z / 100, depth / 100, true);
    }

    public static List<Jack> row(int count, double x, double step, double y, double z, double depth) {
        List<Jack> all = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            all.add(in(i + 1, x + i * step, y, z, depth));
        }
        return List.copyOf(all);
    }
}
