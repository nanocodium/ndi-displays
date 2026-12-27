package dev.nano.ndidisplays.activecam;

import dev.nano.ndidisplays.block.ActiveCamControllerBlockEntity;
import dev.nano.ndidisplays.net.UpdateActiveCamConfigPacket;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * What a player sets in the desk's menu. Only what they changed there is theirs to send: the rest goes
 * out as the desk has it now, since someone else may have set it while the menu was open.
 */
public final class ActiveCamMenu {

    private final ActiveCamControllerBlockEntity desk;
    private final UpdateActiveCamConfigPacket opened;
    private final String openedTarget;

    public String source;
    public boolean live;
    public int resolution;
    public int fps;
    public float workingHeight;
    public float speed;
    public float accel;
    public ActiveCamHeadMode head;
    public String targetName;

    public ActiveCamMenu(ActiveCamControllerBlockEntity desk) {
        this.desk = desk;
        this.opened = now();
        this.openedTarget = nameOf(desk.trackTarget());
        this.source = desk.getSourceName();
        this.live = desk.isLiveRequested();
        this.resolution = desk.getResolution();
        this.fps = desk.getFps();
        this.workingHeight = desk.getWorkingHeight();
        this.speed = desk.getMaxSpeed();
        this.accel = desk.getAcceleration();
        this.head = desk.liveHead();
        this.targetName = openedTarget;
    }

    private UpdateActiveCamConfigPacket now() {
        UUID target = desk.trackTarget();
        return new UpdateActiveCamConfigPacket(desk.getBlockPos(), desk.getSourceName(), desk.isLiveRequested(),
                desk.getResolution(), desk.getFps(), desk.getWorkingHeight(), desk.getMaxSpeed(), desk.getAcceleration(),
                ActiveCamMode.TWO_D.ordinal(), desk.liveHead().ordinal(), target != null, target);
    }

    public UpdateActiveCamConfigPacket packet() {
        UpdateActiveCamConfigPacket now = now();
        UUID target = targetName.equals(openedTarget) ? now.target() : playerNamed(targetName.trim());
        return new UpdateActiveCamConfigPacket(now.pos(),
                source.equals(opened.source()) ? now.source() : source,
                live == opened.live() ? now.live() : live,
                resolution == opened.resolution() ? now.resolution() : resolution,
                fps == opened.fps() ? now.fps() : fps,
                // The pilot moves the height and only the server knows where it is.
                workingHeight == opened.workingHeight() ? UpdateActiveCamConfigPacket.SAME_HEIGHT : workingHeight,
                speed == opened.maxSpeed() ? now.maxSpeed() : speed,
                accel == opened.accel() ? now.accel() : accel,
                now.mode(),
                head.ordinal() == opened.headMode() ? now.headMode() : head.ordinal(),
                target != null, target);
    }

    private String nameOf(@Nullable UUID id) {
        Player player = id == null || desk.getLevel() == null ? null : desk.getLevel().getPlayerByUUID(id);
        return player == null ? "" : player.getGameProfile().getName();
    }

    @Nullable
    private UUID playerNamed(String name) {
        if (desk.getLevel() != null) {
            for (Player player : desk.getLevel().players()) {
                if (player.getGameProfile().getName().equalsIgnoreCase(name)) {
                    return player.getUUID();
                }
            }
        }
        return null;
    }
}
