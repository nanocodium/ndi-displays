package com.rackworks.power;

import net.minecraft.core.Direction;

public final class Placement {
    public static native Placement block(int x, int y, int z, Direction facing);

    public native Direction facing();

    public native double ox();

    public native double oy();

    public native double oz();

    public native double[] point(double x, double y, double z);

    public native double[] toModel(double x, double y, double z);
}
