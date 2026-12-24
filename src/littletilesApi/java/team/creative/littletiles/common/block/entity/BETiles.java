package team.creative.littletiles.common.block.entity;

import team.creative.creativecore.common.util.type.list.Pair;
import team.creative.littletiles.common.block.little.tile.LittleTile;
import team.creative.littletiles.common.block.little.tile.parent.IParentCollection;
import team.creative.littletiles.common.grid.LittleGrid;

public class BETiles {
    public native boolean hasLoaded();

    public native LittleGrid getGrid();

    public native Iterable<Pair<IParentCollection, LittleTile>> allTiles();
}
