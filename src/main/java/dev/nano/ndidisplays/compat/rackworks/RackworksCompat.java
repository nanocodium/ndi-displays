package dev.nano.ndidisplays.compat.rackworks;

import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.block.NdiRouterBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The optional link to RackWorks. Its classes are named only in {@link RackworksSockets} and
 * {@link RackworksViewer}, which are never touched unless it is installed. A version whose add-on API
 * does not fit switches the link off instead of taking the game down.
 */
public final class RackworksCompat {

    private static boolean rackRouter;
    private static boolean on = ModList.get() != null && ModList.get().isLoaded("rackworks");

    private RackworksCompat() {
    }

    public static boolean isOn() {
        return on;
    }

    private static void off(Throwable why) {
        on = false;
        LogUtils.getLogger().warn("[ndidisplays] this RackWorks does not fit the SDI sockets, leaving them off: {}", why.toString());
    }

    /** The 1U router for its racks, with the mod's own blocks and items. */
    public static void registerGear(DeferredRegister<Block> blocks, DeferredRegister<Item> items) {
        if (!on) {
            return;
        }
        try {
            RackRouters.register(blocks, items);
            rackRouter = true;
        } catch (LinkageError | RuntimeException e) {
            LogUtils.getLogger().warn("[ndidisplays] no 1U router for this RackWorks: {}", e.toString());
        }
    }

    /** What RackWorks adds to the creative tab. */
    public static void addItems(Consumer<Item> tab) {
        if (rackRouter) {
            tab.accept(RackRouters.item());
        }
    }

    /** A player set up the router in a slot of the rack at {@code pos}. */
    public static void configureRouter(Level level, BlockPos pos, int slot, Consumer<NdiRouterBlockEntity> change) {
        if (rackRouter) {
            RackRouters.configure(level, pos, slot, change);
        }
    }

    /** Once the block entity types exist. */
    public static void register(List<Supplier<? extends BlockEntityType<?>>> types) {
        if (!on) {
            return;
        }
        try {
            types.forEach(type -> RackworksSockets.register(type.get()));
        } catch (LinkageError | RuntimeException e) {
            off(e);
        }
    }

    public static void registerClient() {
        if (!on) {
            return;
        }
        if (rackRouter) {
            RackRoutersClient.register();
        }
        try {
            RackworksViewer.register();
        } catch (LinkageError | RuntimeException e) {
            LogUtils.getLogger().warn("[ndidisplays] no NDI app for RackWorks' computers: {}", e.toString());
        }
    }

    @Nullable
    static VideoSockets sockets(VideoBlockEntity gear) {
        if (!on) {
            return null;
        }
        try {
            return new RackworksSockets(gear);
        } catch (LinkageError e) {
            off(e);
            return null;
        }
    }
}
