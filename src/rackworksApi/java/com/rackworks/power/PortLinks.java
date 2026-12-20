package com.rackworks.power;

import net.minecraft.nbt.CompoundTag;

import java.util.Map;

public final class PortLinks {
    public static final class End {
        public native NodeKey other();

        public native int otherPort();
    }

    public native End get(int port);

    public native Map<Integer, End> all();

    public native boolean isEmpty();

    public native void save(CompoundTag tag, String name, long origin);

    public native void load(CompoundTag tag, String name, int ports, long origin);
}
