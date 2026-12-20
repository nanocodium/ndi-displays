package com.rackworks.power;

public record NodeKey(long pos, int sub) {
    public static NodeKey of(long pos) {
        throw new AssertionError("signature only");
    }
}
