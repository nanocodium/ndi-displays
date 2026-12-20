package com.rackworks.gear;

import net.minecraft.world.phys.AABB;

public final class GearSpec {
    public enum Kind {
        RACK_UNIT
    }

    public enum Material {
        METAL
    }

    public GearSpec(String id, Kind kind, Material material, Footprint footprint, AABB body, int rackUnits, double mountZ,
                    int tooltipLines, int light, RackGeometry rack, MicCaseGeometry micCase, MicStandGeometry micStand) {
    }
}
