package dev.nano.ndidisplays.testkit;

import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

/**
 * Entry point of the test engine. Inert unless {@code -Dndidisplays.testkit=true} is set, so
 * having the jar in a pack by accident does nothing.
 *
 * <p>Options: {@code ndidisplays.testkit.only} (comma-separated scenario name prefixes),
 * {@code ndidisplays.testkit.seed} (fuzz seed, printed in the report so a run can be repeated),
 * {@code ndidisplays.testkit.rounds} (fuzz intensity multiplier).
 */
@Mod(Testkit.MODID)
public final class Testkit {
    public static final String MODID = "ndidisplays_testkit";
    static final Logger LOG = LogUtils.getLogger();

    public Testkit() {
        if (Boolean.getBoolean("ndidisplays.testkit")) {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                Engine.start();
            } else {
                Crowd.start();
            }
        }
    }
}
