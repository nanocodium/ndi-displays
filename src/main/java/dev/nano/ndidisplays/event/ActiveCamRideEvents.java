package dev.nano.ndidisplays.event;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ActiveCamControllerBlockEntity;
import dev.nano.ndidisplays.entity.ActiveCamGondolaEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Blocks the accidental sneak-dismount for a short moment after mounting, and lets a leaving pilot off. */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ActiveCamRideEvents {

    private ActiveCamRideEvents() {
    }

    /**
     * Back at the desk before the player is saved. Saved in flight, they came back in the air, on a
     * gondola of their own beside the desk's new one.
     */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && player.getVehicle() instanceof ActiveCamGondolaEntity gondola) {
            ActiveCamControllerBlockEntity ctrl = gondola.controller();
            if (ctrl != null) {
                ctrl.releaseControl(player);
            }
        }
    }

    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (!event.isDismounting()) {
            return;
        }
        if (!(event.getEntityBeingMounted() instanceof ActiveCamGondolaEntity gondola)) {
            return;
        }
        if (event.getLevel().isClientSide) {
            if (dev.nano.ndidisplays.client.ActiveCamPilotMode.shouldKeepMounted()) {
                event.setCanceled(true);
            }
            return;
        }
        ActiveCamControllerBlockEntity ctrl = gondola.controller();
        if (ctrl != null && ctrl.isDismountBlocked()) {
            event.setCanceled(true);
        }
    }
}
