package dev.nano.ndidisplays.client;

import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import java.util.Map;
import java.util.WeakHashMap;

/** The tubular motor of a projection screen, for as long as it turns, and the bar arriving at its limit. */
public final class ScreenMotorSound extends AbstractTickableSoundInstance {

    private static final Map<ProjectionScreenBlockEntity, ScreenMotorSound> RUNNING = new WeakHashMap<>();

    private final ProjectionScreenBlockEntity screen;

    private ScreenMotorSound(ProjectionScreenBlockEntity screen) {
        super(SoundEvents.MINECART_RIDING, SoundSource.BLOCKS, RandomSource.create());
        this.screen = screen;
        var pos = screen.getBlockPos();
        x = pos.getX() + 0.5;
        y = pos.getY() + 0.5;
        z = pos.getZ() + 0.5;
        looping = true;
        delay = 0;
        volume = 0.22F;
        pitch = 0.55F + 0.1F * screen.speed();
    }

    /** Called every tick that the motor turns. */
    static void running(ProjectionScreenBlockEntity screen) {
        ScreenMotorSound sound = RUNNING.get(screen);
        if (sound == null || sound.isStopped()) {
            sound = new ScreenMotorSound(screen);
            RUNNING.put(screen, sound);
            Minecraft.getInstance().getSoundManager().play(sound);
        }
    }

    @Override
    public void tick() {
        if (screen.isRemoved() || screen.getLevel() != Minecraft.getInstance().level) {
            stop();
        } else if (!screen.isMoving()) {
            stop();
            screen.getLevel().playLocalSound(x, y, z, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.15F, 0.6F, false);
        }
    }
}
