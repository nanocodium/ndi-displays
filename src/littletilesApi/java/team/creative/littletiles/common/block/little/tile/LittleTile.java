package team.creative.littletiles.common.block.little.tile;

import team.creative.littletiles.common.math.box.LittleBox;

import java.util.Iterator;

public final class LittleTile implements Iterable<LittleBox> {
    @Override
    public native Iterator<LittleBox> iterator();

    public native boolean isTranslucent();
}
