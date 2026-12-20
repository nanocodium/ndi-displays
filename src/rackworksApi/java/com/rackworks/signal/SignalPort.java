package com.rackworks.signal;

public final class SignalPort {
    public static native SignalPort in(String name, int arg, SignalConn conn, int channel, String at);

    public static native SignalPort out(String name, int arg, SignalConn conn, int channel, String at);
}
