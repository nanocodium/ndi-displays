package com.rackworks.client.computing.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

public class ListView extends Widget {
    public record Row(String title, String detail, String icon, int iconColour) {
    }

    public final List<Row> rows = new ArrayList<>();
    public int selected;
    public String empty;
    public IntConsumer onPick;
}
