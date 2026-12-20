package com.rackworks.power;

public final class Port {
    public static native Port inlet(String name, PortType type, int amps);

    public static native Port outlet(String name, int arg, PortType type, int amps, int phase);

    public native Port at(String... connectors);
}
