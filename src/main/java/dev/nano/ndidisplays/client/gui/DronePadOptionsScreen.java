package dev.nano.ndidisplays.client.gui;

import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.client.DroneFlightControl;
import dev.nano.ndidisplays.client.DroneGamepad;
import dev.nano.ndidisplays.client.PadBinding;
import dev.nano.ndidisplays.client.StickBinding;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

import javax.annotation.Nullable;

/** Bind each drone action to a controller button or trigger and pick the RC stick mode. */
public class DronePadOptionsScreen extends NdiScreen {

    private final Screen parent;
    @Nullable
    private ForgeConfigSpec.ConfigValue<String> listening;
    private int listenTicks;
    private int stickSummaryY;

    public DronePadOptionsScreen(Screen parent) {
        super(Component.translatable("gui.ndidisplays.pad.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int colLeft = cx - 210;
        int colRight = cx + 6;
        int topY = 26;
        int rowStep = 21;

        bindCell(colLeft, topY, "gui.ndidisplays.pad.climb", ClientConfig.DRONE_PAD_CLIMB);
        bindCell(colRight, topY, "gui.ndidisplays.pad.descend", ClientConfig.DRONE_PAD_DESCEND);
        bindCell(colLeft, topY + rowStep, "gui.ndidisplays.pad.mode_next", ClientConfig.DRONE_PAD_MODE_NEXT);
        bindCell(colRight, topY + rowStep, "gui.ndidisplays.pad.mode_prev", ClientConfig.DRONE_PAD_MODE_PREV);
        bindCell(colLeft, topY + rowStep * 2, "gui.ndidisplays.pad.brake", ClientConfig.DRONE_PAD_BRAKE);
        bindCell(colRight, topY + rowStep * 2, "gui.ndidisplays.pad.gimbal_reset", ClientConfig.DRONE_PAD_GIMBAL_RESET);
        bindCell(colLeft, topY + rowStep * 3, "gui.ndidisplays.pad.waypoint", ClientConfig.DRONE_PAD_WAYPOINT);
        bindCell(colRight, topY + rowStep * 3, "gui.ndidisplays.pad.menu", ClientConfig.DRONE_PAD_MENU);
        bindCell(colLeft, topY + rowStep * 4, "gui.ndidisplays.pad.path_play", ClientConfig.DRONE_PAD_PATH_PLAY);
        bindCell(colRight, topY + rowStep * 4, "gui.ndidisplays.pad.path_stop", ClientConfig.DRONE_PAD_PATH_STOP);
        bindCell(colLeft, topY + rowStep * 5, "gui.ndidisplays.pad.exit", ClientConfig.DRONE_PAD_EXIT);

        int y = topY + rowStep * 6 + 4;

        addRenderableWidget(CycleButton.builder(DroneFlightControl.StickMode::label)
                .withValues(DroneFlightControl.StickMode.values())
                .withInitialValue(ClientConfig.DRONE_STICK_MODE.get())
                .create(colLeft, y, 204, 20, Component.translatable("gui.ndidisplays.pad.stick_mode"),
                        (b, val) -> {
                            ClientConfig.DRONE_STICK_MODE.set(val);
                            ClientConfig.SPEC.save();
                        }));

        addRenderableWidget(CycleButton.onOffBuilder(ClientConfig.DRONE_PAD_INVERT_LOOK_Y.get())
                .create(colRight, y, 204, 20, Component.translatable("gui.ndidisplays.pad.invert_look"),
                        (b, val) -> {
                            ClientConfig.DRONE_PAD_INVERT_LOOK_Y.set(val);
                            ClientConfig.SPEC.save();
                        }));
        y += 24;

        addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.pad.calibrate"),
                        b -> {
                            if (minecraft != null) {
                                minecraft.setScreen(new DroneStickCalibrateScreen(this));
                            }
                        })
                .bounds(colLeft, y, 420, 20).build());
        y += 22;
        stickSummaryY = y;
        y += 12;

        addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.pad.reset"),
                        b -> resetDefaults())
                .bounds(colLeft, y, 204, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(colRight, y, 204, 20).build());
    }

    private void bindCell(int x, int y, String key, ForgeConfigSpec.ConfigValue<String> value) {
        addRenderableWidget(Button.builder(Component.translatable(key), b -> {})
                .bounds(x, y, 92, 19).build()).active = false;
        addRenderableWidget(Button.builder(bindLabel(value), b -> startListen(value))
                .bounds(x + 94, y, 88, 19).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.pad.clear"),
                        b -> save(value, "unbound"))
                .bounds(x + 184, y, 20, 19).build());
    }

    private Component bindLabel(ForgeConfigSpec.ConfigValue<String> value) {
        if (listening == value) {
            return Component.translatable("gui.ndidisplays.pad.listening");
        }
        return PadBinding.parse(value.get()).label();
    }

    private void startListen(ForgeConfigSpec.ConfigValue<String> value) {
        listening = value;
        listenTicks = 100;
        rebuildWidgets();
    }

    private void save(ForgeConfigSpec.ConfigValue<String> value, String raw) {
        value.set(raw);
        ClientConfig.SPEC.save();
        listening = null;
        rebuildWidgets();
    }

    private void resetDefaults() {
        ClientConfig.DRONE_PAD_CLIMB.set("axis:5");
        ClientConfig.DRONE_PAD_DESCEND.set("axis:4");
        ClientConfig.DRONE_PAD_EXIT.set("button:1+button:6");
        ClientConfig.DRONE_PAD_WAYPOINT.set("button:3");
        ClientConfig.DRONE_PAD_MENU.set("button:7");
        ClientConfig.DRONE_PAD_PATH_PLAY.set("unbound");
        ClientConfig.DRONE_PAD_PATH_STOP.set("unbound");
        ClientConfig.DRONE_PAD_MODE_NEXT.set("button:5");
        ClientConfig.DRONE_PAD_MODE_PREV.set("button:4");
        ClientConfig.DRONE_PAD_GIMBAL_RESET.set("button:10");
        ClientConfig.DRONE_PAD_BRAKE.set("button:9");
        ClientConfig.DRONE_STICK_MODE.set(DroneFlightControl.StickMode.FPS);
        ClientConfig.DRONE_PAD_MOVE_STICK.set("left");
        ClientConfig.DRONE_PAD_LOOK_STICK.set("right");
        ClientConfig.DRONE_PAD_GUID.set("");
        ClientConfig.DRONE_PAD_INVERT_LOOK_Y.set(false);
        ClientConfig.SPEC.save();
        listening = null;
        rebuildWidgets();
    }

    @Override
    public void tick() {
        super.tick();
        if (listening == null) {
            return;
        }
        if (--listenTicks <= 0) {
            listening = null;
            rebuildWidgets();
            return;
        }
        PadBinding.Part part = DroneGamepad.capture();
        if (part != null) {
            save(listening, part.serialize());
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (listening != null && keyCode == 256) {
            listening = null;
            rebuildWidgets();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        StickBinding move = StickBinding.parse(ClientConfig.DRONE_PAD_MOVE_STICK.get());
        StickBinding look = StickBinding.parse(ClientConfig.DRONE_PAD_LOOK_STICK.get());
        graphics.drawCenteredString(font, Component.translatable("gui.ndidisplays.pad.stick_summary",
                        move.label(), look.label()),
                width / 2, stickSummaryY, 0xA0A0A0);
        String padName = DroneGamepad.activePadName();
        Component hint = padName != null
                ? Component.translatable("gui.ndidisplays.pad.detected", padName)
                : (DroneGamepad.anyPadPresent()
                        ? Component.translatable("gui.ndidisplays.pad.hint")
                        : Component.translatable("gui.ndidisplays.pad.no_pad"));
        graphics.drawCenteredString(font, hint, width / 2, height - 14,
                DroneGamepad.anyPadPresent() ? 0xA0A0A0 : 0xFF5555);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
