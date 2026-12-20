package com.rackworks.power;

import java.util.List;

public final class PowerSpec {
    public enum Role {
        LOAD
    }

    public PowerSpec(String id, Role role, List<Port> ports, int watts, boolean threePhase, int capacityVA) {
    }
}
