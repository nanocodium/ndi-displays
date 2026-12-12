package com.rackworks.client.computing;

public interface OsApp {
    String id();

    String title();

    String icon();

    int colour();

    boolean wide();

    String about();

    AppView open(OsContext ctx);
}
