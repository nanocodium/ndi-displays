package dev.nano.ndidisplays.block;

import dev.nano.ndidisplays.net.CameraAimPacket;
import dev.nano.ndidisplays.net.UpdateCameraConfigPacket;

import javax.annotation.Nullable;

/**
 * What a player sets in a camera's menu. Only what they changed there is theirs to send: the rest goes
 * out as the camera has it now, since someone else may have set it while the menu was open.
 */
public final class CameraMenu {

    private static final int[] FPS_PRESETS = {24, 30, 60};

    private final NdiCameraBlockEntity camera;
    private final UpdateCameraConfigPacket opened;

    public String source;
    public boolean active;
    public int resolution;
    public int fps;
    public float fov;
    public float pan;
    public float tilt;
    public float aux1;
    public float aux2;
    public float aux3;
    private float sentFov;
    private float sentPan;
    private float sentTilt;

    public CameraMenu(NdiCameraBlockEntity camera) {
        this.camera = camera;
        this.opened = now();
        this.source = opened.source();
        this.active = opened.active();
        this.resolution = opened.resolution();
        // Snap so the button has a label for it.
        this.fps = closestFps(opened.fps());
        this.fov = sentFov = opened.fov();
        this.pan = sentPan = opened.pan();
        this.tilt = sentTilt = opened.tilt();
        this.aux1 = opened.aux1();
        this.aux2 = opened.aux2();
        this.aux3 = opened.aux3();
    }

    private UpdateCameraConfigPacket now() {
        float a = 0;
        float b = 0;
        float c = 0;
        switch (camera.getKind()) {
            case PTZ -> a = camera.getPtzSpeed();
            case JIB -> {
                a = camera.getJibArmLength();
                b = camera.getJibSweep();
                c = camera.getJibPeriod();
            }
            case TRACK -> {
                a = camera.getTrackSpeed();
                b = camera.getTrackColumn();
            }
            default -> {
            }
        }
        return new UpdateCameraConfigPacket(camera.getBlockPos(), camera.getSourceName(), camera.isActive(),
                camera.getResolutionIndex(), camera.getFps(), camera.getFov(), camera.getPan(), camera.getTilt(), a, b, c);
    }

    /** The framing moved since the last call, already shown on this side, or null if it was not. */
    @Nullable
    public CameraAimPacket aim() {
        if (pan == sentPan && tilt == sentTilt && fov == sentFov) {
            return null;
        }
        camera.aim(pan == sentPan ? camera.getPan() : pan, tilt == sentTilt ? camera.getTilt() : tilt,
                fov == sentFov ? camera.getFov() : fov);
        sentPan = pan;
        sentTilt = tilt;
        sentFov = fov;
        return new CameraAimPacket(camera.getBlockPos(), camera.getPan(), camera.getTilt(), camera.getFov());
    }

    /** Everything but the framing, which {@link #aim} has sent as it was moved. */
    public UpdateCameraConfigPacket packet() {
        UpdateCameraConfigPacket now = now();
        return new UpdateCameraConfigPacket(now.pos(),
                source.equals(opened.source()) ? now.source() : source,
                active == opened.active() ? now.active() : active,
                resolution == opened.resolution() ? now.resolution() : resolution,
                fps == closestFps(opened.fps()) ? now.fps() : fps,
                now.fov(), now.pan(), now.tilt(),
                aux1 == opened.aux1() ? now.aux1() : aux1,
                aux2 == opened.aux2() ? now.aux2() : aux2,
                aux3 == opened.aux3() ? now.aux3() : aux3);
    }

    private static int closestFps(int fps) {
        int best = FPS_PRESETS[0];
        for (int p : FPS_PRESETS) {
            if (Math.abs(p - fps) < Math.abs(best - fps)) {
                best = p;
            }
        }
        return best;
    }
}
