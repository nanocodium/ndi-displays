package dev.nano.ndidisplays.client.computer;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ComputerBlockEntity;
import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * A computer's operating system — native Minecraft rendering, no browser engine anywhere.
 *
 * The whole desktop (wallpaper, icons, windows, taskbar, cursor) is drawn with the same
 * GuiGraphics calls as any Minecraft screen, into whatever framebuffer is bound when
 * {@link #render} runs. {@link Computers} points that at the machine's private render target, so
 * one drawing pass feeds three consumers at once: the in-world monitor, the sit-down screen, and
 * the NDI output.
 *
 * The OS works in a logical 640x360-ish coordinate space scaled up to the output resolution, so
 * the same desktop lays out identically at 854x480 and 1920x1080 — higher resolutions just get
 * crisper scaling, exactly like a real OS display scale.
 *
 * Every app is real: the notepad edits, the files persist (per computer, to disk), paint paints,
 * the image viewer fetches over HTTP, the music player plays the game's records through the
 * sound engine at the block, the NDI monitor shows any live source on the network, the timer and
 * the prompter fill the screen for a show, and the terminal executes its commands.
 */
public final class ComputerOS {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Logical desktop height; width follows the output aspect. */
    public static final int LOGICAL_H = 360;

    static final int C_BAR = 0xFF1B1F27;
    static final int C_WIN = 0xFF22262F;
    static final int C_SIDE = 0xFF1D2129;
    static final int C_FIELD = 0xFF15181E;
    static final int C_KEY = 0xFF333944;
    static final int C_HOT = 0xFF434B59;
    static final int C_EDGE = 0xFF383F4B;
    static final int C_TEXT = 0xFFF0F2F6;
    static final int C_DIM = 0xFF98A1B0;
    static final int C_RED = 0xFFE5484D;

    static final int[] ACCENTS = {0xFF2F7DF6, 0xFF8B5CF6, 0xFFE0468C, 0xFFE5642B, 0xFFC99A12, 0xFF22A06B, 0xFF1497A8};
    static final String[] WALLPAPERS = {"aurora", "stage", "dunes", "waves", "pixels", "graphite"};

    static final int TITLE = 18;
    private static final int TASKBAR = 26;
    private static final int DOCK = 24;
    private static final int MENU_W = 216;
    private static final int MENU_H = 196;
    private static final int ICON_STEP_Y = 46;

    String name;
    final BlockPos pos;
    final Minecraft mc = Minecraft.getInstance();
    final OsUi ui = new OsUi();
    final Font font = ui.font;
    /** The machine this runs on. */
    ComputerBlockEntity machine;

    int wallpaper;
    int accent;
    boolean clock24 = true;
    /** A picture from the drive or the web behind the desktop instead, or empty. */
    String wallpaperUrl = "";
    private OsPicture wallpaperPicture;

    /** The virtual drive: name + kind ("text"/"image") + data (content / URL). */
    final List<OsFile> files = new ArrayList<>();

    private record MenuItem(String label, Runnable run) {
    }

    private record Toast(String text, long until) {
    }

    private final List<OsWindow> windows = new ArrayList<>();
    private final List<AppKind> opened = new ArrayList<>();
    private final List<Toast> toasts = new ArrayList<>();
    private int mouseX = 100;
    private int mouseY = 100;
    private long mouseMovedAt;
    private boolean startOpen;
    private final OsField search = new OsField("", this::launchFound);
    private List<MenuItem> menu = List.of();
    private int menuX;
    private int menuY;
    private OsWindow dragging;
    private OsWindow resizing;
    private OsWindow pressed;
    private int dragDx;
    private int dragDy;
    private OsWindow lastTitleClick;
    private long lastTitleClickAt;

    int width = 640;
    int height = LOGICAL_H;
    /** Keeps this desktop the same as in the other players' games. */
    final DesktopLink link = new DesktopLink(this);
    /** Packed again only when something on the drive changed. */
    private String driveText;
    private boolean driveWaits;
    private boolean driveShared;
    private long discAt;
    /** Logical→output pixel multiplier of the last render pass; apps hosting real surfaces
     * (the browser) use it to run those surfaces at native sharpness. */
    public int pixelScale = 2;

    record OsFile(String name, String kind, String data) {
        Icon icon() {
            return kind.equals("image") ? Icon.PICTURE : Icon.PAGE;
        }
    }

    public ComputerOS(String name, BlockPos pos) {
        this.name = name;
        this.pos = pos;
        this.driveKey = driveKey(pos);
        loadState();
    }

    /** Which drive file this machine owns: its world (or server) and position, not its name. */
    private final String driveKey;

    private static String driveKey(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        String world;
        if (mc.getSingleplayerServer() != null) {
            world = "sp_" + mc.getSingleplayerServer()
                    .getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                    .toAbsolutePath().normalize().getFileName();
        } else if (mc.getCurrentServer() != null) {
            world = "mp_" + mc.getCurrentServer().ip;
        } else {
            world = "unknown";
        }
        String dim = mc.level == null ? "unknown" : mc.level.dimension().location().toString();
        return safe(world) + "/" + safe(dim) + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
    }

    private static String safe(String s) {
        return s.replaceAll("[^A-Za-z0-9._ -]", "_");
    }

    int accent() {
        return ACCENTS[Math.floorMod(accent, ACCENTS.length)];
    }

    static int lighter(int colour) {
        int r = Math.min(255, (colour >> 16 & 255) + 28);
        int gr = Math.min(255, (colour >> 8 & 255) + 28);
        int b = Math.min(255, (colour & 255) + 28);
        return 0xFF000000 | r << 16 | gr << 8 | b;
    }

    // ================================================================ rendering

    /** Draws the whole desktop at the given logical size. Called with the OS target bound. */
    public void render(GuiGraphics g, int lw, int lh) {
        width = lw;
        height = lh;
        ui.begin(pixelScale, lh * pixelScale);
        boolean idle = System.currentTimeMillis() - mouseMovedAt > 2000;

        OsWindow front = focused();
        if (front != null && front.full) {
            g.fill(0, 0, lw, lh, 0xFF000000);
            front.renderFull(g, this, idle);
            if (!idle) {
                pointer(g);
            }
            return;
        }

        wallpaper(g, wallpaper, 0, 0, lw, lh);
        OsWindow under = startOpen || !menu.isEmpty() ? null : at(mouseX, mouseY);
        icons(g, under == null && !startOpen && menu.isEmpty());
        for (OsWindow w : windows) {
            if (!w.minimized) {
                w.render(g, this, w == under, w == front);
            }
        }
        if (dragging != null) {
            int[] to = snap();
            if (to != null) {
                ui.round(g, to[0] + 4, to[1] + 4, to[2] - 8, to[3] - 8, 6, accent() & 0xFFFFFF | 0x60000000);
            }
        }
        taskbar(g);
        if (startOpen) {
            startMenu(g);
        }
        toasts(g);
        contextMenu(g);
        pointer(g);
    }

    /** One of the wallpapers, or the user's own picture for -1. */
    void wallpaper(GuiGraphics g, int which, int x, int y, int w, int h) {
        if (which < 0 && !wallpaperUrl.isEmpty()) {
            if (wallpaperPicture == null || !wallpaperPicture.url.equals(wallpaperUrl)) {
                if (wallpaperPicture != null) {
                    wallpaperPicture.close();
                }
                wallpaperPicture = new OsPicture(wallpaperUrl);
            }
            if (wallpaperPicture.ready()) {
                OsUi.cover(g, wallpaperPicture.texture(), wallpaperPicture.aspect(), x, y, w, h);
                return;
            }
        }
        OsUi.cover(g, mc.getTextureManager().getTexture(new ResourceLocation(NdiDisplays.MODID,
                "textures/os/wallpaper_" + WALLPAPERS[Math.floorMod(which, WALLPAPERS.length)] + ".png")).getId(),
                16 / 9.0F, x, y, w, h);
    }

    private int[] iconAt(int i) {
        int rows = Math.max(1, (height - TASKBAR - 8) / ICON_STEP_Y);
        return new int[]{8 + i / rows * 54, 10 + i % rows * ICON_STEP_Y};
    }

    private void icons(GuiGraphics g, boolean live) {
        AppKind[] apps = AppKind.values();
        for (int i = 0; i < apps.length; i++) {
            int[] at = iconAt(i);
            if (live && in(at[0], at[1] - 3, 48, 43)) {
                ui.round(g, at[0], at[1] - 3, 48, 43, 5, 0x30FFFFFF);
            }
            ui.icon(g, apps[i].icon, at[0] + 11, at[1], 26, OsUi.WHITE);
            ui.centred(g, apps[i].label, at[0] + 25, at[1] + 30, 0xA0000000);
            ui.centred(g, apps[i].label, at[0] + 24, at[1] + 29, C_TEXT);
        }
    }

    private boolean in(int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    /** Apps on the bar: the ones always there, then whatever else is open. */
    private List<AppKind> dock() {
        List<AppKind> all = new ArrayList<>(List.of(AppKind.BROWSER, AppKind.FILES, AppKind.NDI, AppKind.TIMER));
        for (AppKind kind : opened) {
            if (!all.contains(kind)) {
                all.add(kind);
            }
        }
        return all;
    }

    private int dockX() {
        return (width - (dock().size() + 1) * DOCK) / 2;
    }

    private void taskbar(GuiGraphics g) {
        int by = height - TASKBAR;
        g.fill(0, by, width, height, 0xE8161A21);
        g.fill(0, by, width, by + 1, 0x30FFFFFF);
        int x = dockX();
        if (startOpen || in(x, by, DOCK, TASKBAR)) {
            ui.round(g, x + 1, by + 2, DOCK - 2, TASKBAR - 4, 4, 0x28FFFFFF);
        }
        ui.icon(g, Icon.START, x + 4, by + 5, 16, lighter(accent()));
        for (AppKind kind : dock()) {
            x += DOCK;
            OsWindow w = window(kind);
            boolean front = w != null && w == focused() && !w.minimized;
            if (front || in(x, by, DOCK, TASKBAR)) {
                ui.round(g, x + 1, by + 2, DOCK - 2, TASKBAR - 4, 4, front ? 0x28FFFFFF : 0x18FFFFFF);
                if (!front && menu.isEmpty() && !startOpen) {
                    tip(g, kind.label, x + DOCK / 2, by - 4);
                }
            }
            ui.icon(g, kind.icon, x + 4, by + 4, 16, OsUi.WHITE);
            if (w != null) {
                int mark = front ? 8 : 3;
                ui.round(g, x + DOCK / 2.0F - mark / 2.0F, height - 4, mark, 2, 1, front ? lighter(accent()) : C_DIM);
            }
        }

        LocalDateTime now = LocalDateTime.now();
        String time = clock(now);
        String date = now.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ROOT));
        int right = width - 8;
        ui.text(g, time, right - font.width(time), by + 4, C_TEXT);
        ui.text(g, date, right - font.width(date), by + 14, C_DIM);
        right -= Math.max(font.width(time), font.width(date)) + 8;
        if (machine != null && machine.isLocked()) {
            ui.icon(g, Icon.LOCK, right - 10, by + 8, 10, C_DIM);
            right -= 16;
        }
        boolean air = machine != null && machine.isBroadcasting();
        ui.icon(g, Icon.AIR, right - 13, by + 6, 13, air ? C_RED : 0xFF5A6270);
        if (in(right - 16, by, 18, TASKBAR)) {
            tip(g, air ? "On NDI as " + name : "NDI is off", Math.min(right - 6, width - 90), by - 4);
        }
        ui.text(g, name, 8, by + 9, dockX() - 14, C_DIM);
    }

    String clock(LocalDateTime t) {
        return t.format(DateTimeFormatter.ofPattern(clock24 ? "HH:mm" : "h:mm a", Locale.ROOT));
    }

    private void tip(GuiGraphics g, String text, int middle, int bottom) {
        int w = font.width(text) + 10;
        int x = clamp(middle - w / 2, 2, width - w - 2);
        ui.framed(g, x, bottom - 14, w, 14, 3, C_BAR, C_EDGE);
        ui.text(g, text, x + 5, bottom - 11, C_TEXT);
    }

    // ---------------------------------------------------------------- start menu

    private int menuLeft() {
        return clamp(dockX() - 30, 4, width - MENU_W - 4);
    }

    private int menuTop() {
        return height - TASKBAR - MENU_H - 6;
    }

    private List<AppKind> foundApps() {
        String wanted = search.get().trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(AppKind.values()).filter(k -> k.label.toLowerCase(Locale.ROOT).contains(wanted)).toList();
    }

    private List<OsFile> foundFiles() {
        String wanted = search.get().trim().toLowerCase(Locale.ROOT);
        return files.stream().filter(f -> f.name().toLowerCase(Locale.ROOT).contains(wanted)).limit(3).toList();
    }

    private void launchFound() {
        if (!foundApps().isEmpty()) {
            open(foundApps().get(0));
        } else if (!foundFiles().isEmpty()) {
            openFile(foundFiles().get(0));
        }
        startOpen = false;
    }

    private void startMenu(GuiGraphics g) {
        int x = menuLeft();
        int y = menuTop();
        ui.shadow(g, x, y, MENU_W, MENU_H, 14, 0.6F);
        ui.framed(g, x, y, MENU_W, MENU_H, 8, 0xFF1E232B, C_EDGE);
        ui.framed(g, x + 10, y + 10, MENU_W - 20, 16, 5, C_FIELD, accent());
        ui.icon(g, Icon.SEARCH, x + 14, y + 13, 10, C_DIM);
        search.draw(g, ui, x + 28, y + 14, MENU_W - 46, true, "");
        if (search.get().isEmpty()) {
            ui.text(g, "Search apps and files", x + 32, y + 14, 0xFF6C7585);
        }
        List<AppKind> apps = foundApps();
        for (int i = 0; i < apps.size(); i++) {
            int ax = x + 8 + i % 5 * 40;
            int ay = y + 34 + i / 5 * 38;
            if (in(ax, ay, 40, 36)) {
                ui.round(g, ax, ay, 40, 36, 5, 0x20FFFFFF);
            }
            ui.icon(g, apps.get(i).icon, ax + 10, ay + 3, 20, OsUi.WHITE);
            ui.centred(g, apps.get(i).label, ax + 20, ay + 25, C_TEXT);
        }
        List<OsFile> found = foundFiles();
        for (int i = 0; i < found.size() && apps.size() <= 10; i++) {
            int fy = y + 34 + (apps.size() + 4) / 5 * 38 + i * 15;
            if (in(x + 8, fy, MENU_W - 16, 14)) {
                ui.round(g, x + 8, fy, MENU_W - 16, 14, 4, 0x20FFFFFF);
            }
            ui.icon(g, found.get(i).icon(), x + 12, fy + 1, 12, OsUi.WHITE);
            ui.text(g, found.get(i).name(), x + 30, fy + 3, MENU_W - 50, C_TEXT);
        }
        int fy = y + MENU_H - 22;
        g.fill(x + 1, fy, x + MENU_W - 1, fy + 1, C_EDGE);
        ui.round(g, x + 10, fy + 4, 14, 14, 7, accent());
        ui.centred(g, initial(name), x + 17, fy + 7, C_TEXT);
        ui.text(g, name.replace("MC Computer ", ""), x + 30, fy + 7, MENU_W - 80, C_TEXT);
        for (int i = 0; i < 2; i++) {
            int bx = x + MENU_W - 42 + i * 18;
            if (in(bx, fy + 3, 16, 16)) {
                ui.round(g, bx, fy + 3, 16, 16, 4, 0x28FFFFFF);
                tip(g, i == 0 ? "Settings" : "Close everything", bx + 8, fy);
            }
            ui.icon(g, i == 0 ? Icon.GEAR : Icon.POWER, bx + 2, fy + 5, 12, C_TEXT);
        }
    }

    private void startMenuPress(int mx, int my) {
        int x = menuLeft();
        int y = menuTop();
        if (mx < x || my < y || mx >= x + MENU_W || my >= y + MENU_H) {
            startOpen = false;
            return;
        }
        List<AppKind> apps = foundApps();
        for (int i = 0; i < apps.size(); i++) {
            if (in(x + 8 + i % 5 * 40, y + 34 + i / 5 * 38, 40, 36)) {
                startOpen = false;
                open(apps.get(i));
                return;
            }
        }
        List<OsFile> found = foundFiles();
        for (int i = 0; i < found.size() && apps.size() <= 10; i++) {
            if (in(x + 8, y + 34 + (apps.size() + 4) / 5 * 38 + i * 15, MENU_W - 16, 14)) {
                startOpen = false;
                openFile(found.get(i));
                return;
            }
        }
        int fy = y + MENU_H - 22;
        if (in(x + MENU_W - 42, fy + 3, 16, 16)) {
            startOpen = false;
            open(AppKind.SETTINGS);
        } else if (in(x + MENU_W - 24, fy + 3, 16, 16)) {
            startOpen = false;
            new ArrayList<>(windows).forEach(this::close);
        }
    }

    // ---------------------------------------------------------------- small things on top

    void notify(String text) {
        toasts.add(new Toast(text, System.currentTimeMillis() + 2600));
    }

    private void toasts(GuiGraphics g) {
        toasts.removeIf(t -> System.currentTimeMillis() > t.until);
        int y = height - TASKBAR - 8;
        for (Toast t : toasts) {
            int w = font.width(t.text) + 28;
            y -= 20;
            ui.shadow(g, width - w - 8, y, w, 18, 8, 0.5F);
            ui.framed(g, width - w - 8, y, w, 18, 5, C_BAR, C_EDGE);
            ui.icon(g, Icon.TICK, width - w - 2, y + 4, 10, lighter(accent()));
            ui.text(g, t.text, width - w + 13, y + 5, C_TEXT);
            y -= 3;
        }
    }

    /** Opens a menu at the pointer. Pairs of a label and what it does. */
    void menu(Object... pairs) {
        List<MenuItem> items = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            items.add(new MenuItem((String) pairs[i], (Runnable) pairs[i + 1]));
        }
        menu = items;
        menuX = Math.min(mouseX, width - menuWidth() - 2);
        menuY = Math.min(mouseY, height - items.size() * 15 - 8);
    }

    private int menuWidth() {
        return menu.stream().mapToInt(i -> font.width(i.label)).max().orElse(0) + 22;
    }

    private void contextMenu(GuiGraphics g) {
        if (menu.isEmpty()) {
            return;
        }
        int w = menuWidth();
        int h = menu.size() * 15 + 6;
        ui.shadow(g, menuX, menuY, w, h, 10, 0.5F);
        ui.framed(g, menuX, menuY, w, h, 5, 0xFF262B35, C_EDGE);
        for (int i = 0; i < menu.size(); i++) {
            int y = menuY + 3 + i * 15;
            if (in(menuX, y, w, 15)) {
                ui.round(g, menuX + 3, y, w - 6, 15, 3.5F, accent());
            }
            ui.text(g, menu.get(i).label, menuX + 11, y + 4, C_TEXT);
        }
    }

    /** The pointer belongs on the NDI output too. */
    private void pointer(GuiGraphics g) {
        ui.icon(g, Icon.POINTER, mouseX - 1, mouseY, 13, OsUi.WHITE);
    }

    // ================================================================ input (logical coords)

    public void mouseMove(int x, int y) {
        int nx = clamp(x, 0, width - 1);
        int ny = clamp(y, 0, height - 1);
        if (nx != mouseX || ny != mouseY) {
            mouseMovedAt = System.currentTimeMillis();
        }
        mouseX = nx;
        mouseY = ny;
        if (dragging != null) {
            if (dragging.maximized) {
                // pulled off the top: back to its old size, under the pointer
                float along = (mouseX - dragging.x) / (float) dragging.w;
                toggleMaximize(dragging);
                dragDx = Math.round(dragging.w * along);
                dragDy = 8;
            }
            dragging.x = clamp(mouseX - dragDx, -dragging.w + 50, width - 30);
            dragging.y = clamp(mouseY - dragDy, 0, height - TASKBAR - TITLE);
        } else if (resizing != null) {
            resizing.w = clamp(mouseX - resizing.x + dragDx, 150, width);
            resizing.h = clamp(mouseY - resizing.y + dragDy, 90, height - TASKBAR);
        } else {
            OsWindow w = pressed != null ? pressed : focused();
            if (w != null && !w.minimized) {
                w.app.move(mouseX - w.clientX(), mouseY - w.clientY());
            }
        }
    }

    /** Where a window let go here would go: a half, or everything. */
    private int[] snap() {
        int h = height - TASKBAR;
        if (mouseY <= 1) {
            return new int[]{0, 0, width, h};
        }
        if (mouseX <= 2) {
            return new int[]{0, 0, width / 2, h};
        }
        return mouseX >= width - 3 ? new int[]{width / 2, 0, width - width / 2, h} : null;
    }

    public void mouseDown(int x, int y, int button) {
        mouseMove(x, y);
        mouseMovedAt = System.currentTimeMillis();
        OsWindow front = focused();
        if (front != null && front.full) {
            if (in(width - 26, 6, 20, 20)) {
                front.full = false;
            } else {
                pressed = front;
                front.app.press(mouseX, mouseY, button);
            }
            return;
        }
        if (!menu.isEmpty()) {
            List<MenuItem> items = menu;
            int w = menuWidth();
            menu = List.of();
            for (int i = 0; i < items.size(); i++) {
                if (in(menuX, menuY + 3 + i * 15, w, 15)) {
                    items.get(i).run.run();
                    return;
                }
            }
            return;
        }
        int by = height - TASKBAR;
        if (startOpen && y < by) {
            startMenuPress(mouseX, mouseY);
            return;
        }
        if (y >= by) {
            int slot = Math.floorDiv(mouseX - dockX(), DOCK);
            List<AppKind> dock = dock();
            if (slot == 0) {
                toggleStart();
                return;
            }
            startOpen = false;
            if (slot >= 1 && slot <= dock.size()) {
                AppKind kind = dock.get(slot - 1);
                OsWindow w = window(kind);
                if (w == null) {
                    open(kind);
                } else if (button == 1) {
                    menu("Close " + kind.label, (Runnable) () -> close(w));
                } else if (w.minimized || w != front) {
                    w.minimized = false;
                    focus(w);
                } else {
                    minimize(w);
                }
            }
            return;
        }

        OsWindow w = at(mouseX, mouseY);
        if (w == null) {
            AppKind[] apps = AppKind.values();
            for (int i = 0; i < apps.length; i++) {
                int[] at = iconAt(i);
                if (in(at[0], at[1] - 3, 48, 43)) {
                    open(apps[i]);
                    return;
                }
            }
            if (button == 1) {
                menu("Next wallpaper", (Runnable) () -> {
                    wallpaper = (wallpaper + 1) % WALLPAPERS.length;
                    saveState();
                }, "Show desktop", (Runnable) () -> windows.forEach(o -> o.minimized = true),
                        "Settings", (Runnable) () -> open(AppKind.SETTINGS));
            }
            return;
        }
        focus(w);
        if (!w.maximized && mouseX >= w.x + w.w - 8 && mouseY >= w.y + w.h - 8) {
            resizing = w;
            dragDx = w.x + w.w - mouseX;
            dragDy = w.y + w.h - mouseY;
        } else if (mouseY < w.y + TITLE) {
            int key = (w.x + w.w - 3 - mouseX) / 18;
            if (mouseX < w.x + w.w - 3 && key == 0) {
                close(w);
            } else if (key == 1) {
                toggleMaximize(w);
            } else if (key == 2) {
                minimize(w);
            } else {
                long nowMs = System.currentTimeMillis();
                if (w == lastTitleClick && nowMs - lastTitleClickAt < 400L) {
                    toggleMaximize(w);
                    lastTitleClick = null;
                    return;
                }
                lastTitleClick = w;
                lastTitleClickAt = nowMs;
                dragging = w;
                dragDx = mouseX - w.x;
                dragDy = mouseY - w.y;
                draggedFrom = new int[]{mouseX, mouseY};
            }
        } else {
            pressed = w;
            w.app.press(mouseX - w.clientX(), mouseY - w.clientY(), button);
        }
    }

    private int[] draggedFrom = {0, 0};

    public void mouseUp(int x, int y, int button) {
        mouseMove(x, y);
        if (dragging != null) {
            int[] to = mouseX == draggedFrom[0] && mouseY == draggedFrom[1] ? null : snap();
            if (to != null && to[2] == width) {
                dragging.y = 20;
                toggleMaximize(dragging);
            } else if (to != null) {
                dragging.x = to[0];
                dragging.y = to[1];
                dragging.w = to[2];
                dragging.h = to[3];
            }
        }
        dragging = null;
        resizing = null;
        if (pressed != null) {
            OsWindow w = pressed;
            pressed = null;
            w.app.release(mouseX - w.clientX(), mouseY - w.clientY(), button);
        }
    }

    public void scroll(double amount) {
        OsWindow w = focused() != null && focused().full ? focused() : at(mouseX, mouseY);
        if (w != null && !startOpen) {
            w.app.scroll(amount);
        }
    }

    public void keyDown(int key, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (key == GLFW.GLFW_KEY_LEFT_SUPER || ctrl && key == GLFW.GLFW_KEY_SPACE) {
            toggleStart();
            return;
        }
        if (startOpen) {
            search.key(key, mods);
            return;
        }
        OsWindow f = focused();
        if (f == null) {
            return;
        }
        if (key == GLFW.GLFW_KEY_F11) {
            f.full = !f.full;
        } else if (ctrl && key == GLFW.GLFW_KEY_W) {
            close(f);
        } else {
            f.app.keyDown(key, mods);
        }
    }

    public void charTyped(char c) {
        OsWindow f = focused();
        if (startOpen) {
            search.type(c);
        } else if (f != null) {
            f.app.charTyped(c);
        }
    }

    private void toggleStart() {
        OsWindow f = focused();
        if (f != null) {
            f.full = false;
        }
        startOpen = !startOpen;
        search.set("");
    }

    // ================================================================ window management

    /** The window the keys go to: the front one that is not put away. */
    private OsWindow focused() {
        for (int i = windows.size() - 1; i >= 0; i--) {
            if (!windows.get(i).minimized) {
                return windows.get(i);
            }
        }
        return null;
    }

    private OsWindow at(int x, int y) {
        for (int i = windows.size() - 1; i >= 0; i--) {
            if (!windows.get(i).minimized && windows.get(i).contains(x, y)) {
                return windows.get(i);
            }
        }
        return null;
    }

    private OsWindow window(AppKind kind) {
        return windows.stream().filter(w -> w.kind == kind).findFirst().orElse(null);
    }

    private void focus(OsWindow w) {
        windows.remove(w);
        windows.add(w);
    }

    private void minimize(OsWindow w) {
        w.minimized = true;
        w.full = false;
    }

    /** Opens the app, or brings it to the front. */
    OsApp open(AppKind kind) {
        OsWindow w = window(kind);
        if (w == null) {
            w = new OsWindow(kind, kind.start.apply(this));
            w.w = Math.min(w.app.preferredW(), width - 8);
            w.h = Math.min(w.app.preferredH() + TITLE, height - TASKBAR - 4);
            int n = windows.size();
            w.x = clamp((width - w.w) / 2 + (n % 5 - 2) * 14 + 20, 4, Math.max(4, width - w.w - 4));
            w.y = clamp((height - TASKBAR - w.h) / 2 + (n % 5 - 2) * 10, 2, Math.max(2, height - TASKBAR - w.h - 2));
            windows.add(w);
            opened.add(kind);
        }
        w.minimized = false;
        focus(w);
        return w.app;
    }

    /** Fills the whole output with an app's window, or stops. */
    void toggleFull(OsApp app) {
        for (OsWindow w : windows) {
            if (w.app == app) {
                w.full = !w.full;
            }
        }
    }

    boolean isFull(OsApp app) {
        return windows.stream().anyMatch(w -> w.app == app && w.full);
    }

    /** True while nobody is touching the pointer, so controls can get out of the picture. */
    boolean pointerIdle() {
        return System.currentTimeMillis() - mouseMovedAt > 2000;
    }

    private void toggleMaximize(OsWindow w) {
        if (w.maximized) {
            w.x = w.restoreX;
            w.y = w.restoreY;
            w.w = w.restoreW;
            w.h = w.restoreH;
            w.maximized = false;
        } else {
            w.restoreX = w.x;
            w.restoreY = w.y;
            w.restoreW = w.w;
            w.restoreH = w.h;
            w.x = 0;
            w.y = 0;
            w.w = width;
            w.h = height - TASKBAR;
            w.maximized = true;
        }
    }

    private void close(OsWindow w) {
        w.app.onClose();
        windows.remove(w);
        opened.remove(w.kind);
    }

    /** Block removed / world left: release textures and sounds, save the drive. */
    public void shutdown() {
        stopDisc();
        for (OsWindow w : new ArrayList<>(windows)) {
            close(w);
        }
        if (wallpaperPicture != null) {
            wallpaperPicture.close();
            wallpaperPicture = null;
        }
        saveState();
    }

    // ================================================================ shared services for apps

    /** The machine got a new name: only the label changes, the drive stays with the machine. */
    boolean rename(String to) {
        // The drive belongs to the machine (world + position), so a rename never clashes.
        name = to;
        saveState();
        return true;
    }

    void saveFile(String fname, String kind, String data) {
        OsFile file = new OsFile(fname, kind, data);
        for (int i = 0; i < files.size(); i++) {
            if (files.get(i).name().equals(fname)) {
                files.set(i, file);
                saveState();
                return;
            }
        }
        files.add(file);
        saveState();
    }

    void openFile(OsFile file) {
        if (file.kind().equals("image") && file.data().isEmpty()) {
            notify("That picture is only on another player's disk");
            return;
        }
        if (file.kind().equals("image")) {
            ((ImageViewerApp) open(AppKind.IMAGES)).show(file.data());
        } else {
            ((NotepadApp) open(AppKind.NOTEPAD)).load(file.name(), file.data());
        }
    }

    /** The game's records, played positionally at the computer — the block IS the speaker. */
    static final Object[][] DISCS = {
            {"C418 — 13", SoundEvents.MUSIC_DISC_13}, {"C418 — Cat", SoundEvents.MUSIC_DISC_CAT},
            {"C418 — Blocks", SoundEvents.MUSIC_DISC_BLOCKS},
            {"C418 — Chirp", SoundEvents.MUSIC_DISC_CHIRP},
            {"C418 — Far", SoundEvents.MUSIC_DISC_FAR}, {"C418 — Mall", SoundEvents.MUSIC_DISC_MALL},
            {"C418 — Mellohi", SoundEvents.MUSIC_DISC_MELLOHI},
            {"C418 — Stal", SoundEvents.MUSIC_DISC_STAL},
            {"C418 — Strad", SoundEvents.MUSIC_DISC_STRAD},
            {"C418 — Ward", SoundEvents.MUSIC_DISC_WARD}, {"C418 — 11", SoundEvents.MUSIC_DISC_11},
            {"C418 — Wait", SoundEvents.MUSIC_DISC_WAIT},
            {"Lena Raine — Otherside", SoundEvents.MUSIC_DISC_OTHERSIDE},
            {"Lena Raine — Pigstep", SoundEvents.MUSIC_DISC_PIGSTEP},
            {"Aaron Cherof — Relic", SoundEvents.MUSIC_DISC_RELIC},
    };

    SimpleSoundInstance nowPlaying;
    int nowPlayingIdx = -1;

    void playDisc(int idx) {
        stopDisc();
        SoundEvent ev = (SoundEvent) DISCS[idx][1];
        nowPlaying = SimpleSoundInstance.forRecord(ev, Vec3.atCenterOf(pos));
        nowPlayingIdx = idx;
        discAt = System.currentTimeMillis();
        mc.getSoundManager().play(nowPlaying);
    }

    void stopDisc() {
        if (nowPlaying != null) {
            mc.getSoundManager().stop(nowPlaying);
            nowPlaying = null;
            nowPlayingIdx = -1;
        }
    }

    boolean discPlaying() {
        return nowPlaying != null && mc.getSoundManager().isActive(nowPlaying);
    }

    // ================================================================ persistence

    private Path computersDir() {
        return mc.gameDirectory.toPath().resolve("ndidisplays").resolve("computers");
    }

    /** Drives used to be one file per name, shared by every machine and world with that name. */
    private Path legacyStateFile(String of) {
        return computersDir().resolve(safe(of) + ".json");
    }

    private Path stateFile() {
        return computersDir().resolve(driveKey + ".json");
    }

    void saveState() {
        driveText = null;
        try {
            JsonObject root = new JsonObject();
            root.addProperty("shared", driveShared);
            root.addProperty("wallpaper", wallpaper);
            root.addProperty("wallpaperUrl", wallpaperUrl);
            root.addProperty("accent", accent);
            root.addProperty("clock24", clock24);
            JsonArray arr = new JsonArray();
            for (OsFile f : files) {
                JsonObject o = new JsonObject();
                o.addProperty("name", f.name());
                o.addProperty("kind", f.kind());
                o.addProperty("data", f.data());
                arr.add(o);
            }
            root.add("files", arr);
            Path file = stateFile();
            Files.createDirectories(file.getParent());
            Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("[ndidisplays] computer '{}' could not save its drive: {}", name,
                    e.toString());
        }
    }

    private void loadState() {
        try {
            Path file = stateFile();
            if (!Files.exists(file) && Files.exists(legacyStateFile(name))) {
                // First start after the change: take a copy of the old name-keyed drive.
                file = legacyStateFile(name);
            }
            if (!Files.exists(file)) {
                files.add(new OsFile("welcome.txt", "text",
                        "Welcome to " + name.replace("MC Computer ", "") + "!\n\nThis machine is a live NDI source:"
                        + " whatever is on this screen\nis on the network.\n\nNotes, Paint and Images save to Files.\n"
                        + "Timer and Prompter fill the whole screen with F11."));
                return;
            }
            JsonObject root = JsonParser.parseString(
                    Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            driveShared = root.has("shared") && root.get("shared").getAsBoolean();
            wallpaper = root.has("wallpaper") ? root.get("wallpaper").getAsInt() : 0;
            wallpaperUrl = root.has("wallpaperUrl") ? root.get("wallpaperUrl").getAsString() : "";
            accent = root.has("accent") ? root.get("accent").getAsInt() : 0;
            clock24 = !root.has("clock24") || root.get("clock24").getAsBoolean();
            if (root.has("files")) {
                for (var el : root.getAsJsonArray("files")) {
                    JsonObject o = el.getAsJsonObject();
                    files.add(new OsFile(o.get("name").getAsString(), o.get("kind").getAsString(),
                            o.get("data").getAsString()));
                }
            }
        } catch (Exception e) {
            LOGGER.warn("[ndidisplays] computer '{}' could not load its drive: {}", name,
                    e.toString());
        }
    }

    // ================================================================ shared with other players

    /** All of a desktop's own pictures together, as far as they are sent along. */
    private static final int MOST_PICTURES = 480 * 1024;

    /**
     * Everything another player's game needs to draw this same desktop, in parts so that a moved pointer
     * does not send the notes again. Windows come first: an app's part needs its window.
     */
    public Map<String, String> parts(boolean all) {
        Map<String, String> parts = new LinkedHashMap<>();
        if (all) {
            parts.put("drive", drive());
        }
        parts.put("desk", desk().toString());
        if (all) {
            for (OsWindow w : windows) {
                parts.put(w.kind.name(), w.app.saveAll().toString());
            }
        }
        return parts;
    }

    /** Whether there is such a part now; an app's is gone with its window. */
    boolean has(String key) {
        return key.equals("desk") || key.equals("drive") || windows.stream().anyMatch(w -> w.kind.name().equals(key));
    }

    private JsonObject desk() {
        JsonObject o = new JsonObject();
        o.addProperty("x", mouseX);
        o.addProperty("y", mouseY);
        JsonArray all = new JsonArray();
        for (OsWindow w : windows) {
            JsonObject one = new JsonObject();
            one.addProperty("app", w.kind.name());
            JsonArray at = new JsonArray();
            for (int n : new int[]{w.x, w.y, w.w, w.h, w.restoreX, w.restoreY, w.restoreW, w.restoreH}) {
                at.add(n);
            }
            one.add("at", at);
            one.addProperty("is", (w.minimized ? 1 : 0) | (w.maximized ? 2 : 0) | (w.full ? 4 : 0));
            all.add(one);
        }
        o.add("windows", all);
        JsonArray bar = new JsonArray();
        opened.forEach(k -> bar.add(k.name()));
        o.add("opened", bar);
        o.addProperty("start", startOpen);
        o.add("search", search.save());
        JsonArray items = new JsonArray();
        menu.forEach(i -> items.add(i.label));
        o.add("menu", items);
        o.addProperty("menuX", menuX);
        o.addProperty("menuY", menuY);
        JsonArray notes = new JsonArray();
        for (Toast t : toasts) {
            JsonObject one = new JsonObject();
            one.addProperty("text", t.text);
            one.addProperty("until", t.until);
            notes.add(one);
        }
        o.add("toasts", notes);
        o.addProperty("disc", nowPlayingIdx);
        o.addProperty("discAt", discAt);
        return o;
    }

    private String drive() {
        if (driveText != null && !driveWaits) {
            return driveText;
        }
        driveWaits = false;
        JsonObject o = new JsonObject();
        o.addProperty("wallpaper", wallpaper);
        o.addProperty("wallpaperUrl", shared(wallpaperUrl));
        o.addProperty("accent", accent);
        o.addProperty("clock24", clock24);
        JsonArray all = new JsonArray();
        int left = MOST_PICTURES;
        for (OsFile f : files) {
            String data = f.data();
            if (f.kind().equals("image")) {
                data = shared(OsPicture.normalize(data));
                if (data.startsWith("data:")) {
                    left -= data.length();
                    data = left < 0 ? "" : data;
                }
            }
            JsonObject one = new JsonObject();
            one.addProperty("name", f.name());
            one.addProperty("kind", f.kind());
            one.addProperty("data", data);
            all.add(one);
        }
        o.add("files", all);
        driveText = o.toString();
        return driveText;
    }

    private String shared(String url) {
        String to = SharedPictures.share(url);
        driveWaits |= to.isEmpty() && url.startsWith("file:");
        return to;
    }

    /** Shows what another player's game sent. */
    void apply(String key, JsonObject from, long shift) {
        switch (key) {
            case "desk" -> applyDesk(from, shift);
            case "drive" -> applyDrive(from);
            default -> {
                for (OsWindow w : windows) {
                    if (w.kind.name().equals(key)) {
                        w.app.loadAll(from, shift);
                    }
                }
            }
        }
    }

    private void applyDesk(JsonObject o, long shift) {
        int x = clamp(o.get("x").getAsInt(), 0, width - 1);
        int y = clamp(o.get("y").getAsInt(), 0, height - 1);
        if (x != mouseX || y != mouseY) {
            mouseMovedAt = System.currentTimeMillis();
        }
        mouseX = x;
        mouseY = y;
        dragging = null;
        resizing = null;
        pressed = null;
        List<OsWindow> now = new ArrayList<>();
        for (var el : o.getAsJsonArray("windows")) {
            JsonObject one = el.getAsJsonObject();
            AppKind kind = AppKind.valueOf(one.get("app").getAsString());
            if (now.stream().anyMatch(w -> w.kind == kind)) {
                continue;
            }
            OsWindow w = window(kind);
            if (w == null) {
                w = new OsWindow(kind, kind.start.apply(this));
            }
            JsonArray at = one.getAsJsonArray("at");
            w.x = clamp(at.get(0).getAsInt(), -2000, 2000);
            w.y = clamp(at.get(1).getAsInt(), 0, 2000);
            w.w = clamp(at.get(2).getAsInt(), 40, 2000);
            w.h = clamp(at.get(3).getAsInt(), 40, 2000);
            w.restoreX = clamp(at.get(4).getAsInt(), -2000, 2000);
            w.restoreY = clamp(at.get(5).getAsInt(), 0, 2000);
            w.restoreW = clamp(at.get(6).getAsInt(), 0, 2000);
            w.restoreH = clamp(at.get(7).getAsInt(), 0, 2000);
            int is = one.get("is").getAsInt();
            w.minimized = (is & 1) != 0;
            w.maximized = (is & 2) != 0;
            w.full = (is & 4) != 0;
            now.add(w);
        }
        int disc = o.get("disc").getAsInt();
        long at = o.get("discAt").getAsLong();
        for (OsWindow w : windows) {
            if (!now.contains(w)) {
                w.app.onClose();
            }
        }
        windows.clear();
        windows.addAll(now);
        opened.clear();
        o.getAsJsonArray("opened").forEach(k -> opened.add(AppKind.valueOf(k.getAsString())));
        startOpen = o.get("start").getAsBoolean();
        search.load(o.getAsJsonObject("search"));
        List<MenuItem> items = new ArrayList<>();
        // only the game it was opened in knows what its lines do
        o.getAsJsonArray("menu").forEach(l -> items.add(new MenuItem(l.getAsString(), () -> {
        })));
        menu = items;
        menuX = o.get("menuX").getAsInt();
        menuY = o.get("menuY").getAsInt();
        toasts.clear();
        for (var el : o.getAsJsonArray("toasts")) {
            if (toasts.size() == 8) {
                break;
            }
            JsonObject one = el.getAsJsonObject();
            toasts.add(new Toast(one.get("text").getAsString(), Math.min(System.currentTimeMillis() + 5000, one.get("until").getAsLong() + shift)));
        }
        playToo(disc, at + shift);
    }

    /** A record put on by someone else, unless it was put on before this player came. */
    private void playToo(int disc, long at) {
        if (disc < 0 || disc >= DISCS.length) {
            stopDisc();
        } else if (disc != nowPlayingIdx || Math.abs(at - discAt) > 1500) {
            stopDisc();
            if (System.currentTimeMillis() - at < 5000) {
                playDisc(disc);
            }
            nowPlayingIdx = disc;
            discAt = at;
        }
    }

    private void applyDrive(JsonObject o) {
        if (!driveShared) {
            // This player's own drive from before computers were shared is put aside, not lost.
            try {
                Path own = stateFile();
                if (Files.exists(own)) {
                    Files.copy(own, own.resolveSibling(own.getFileName() + ".before-sharing"));
                }
            } catch (java.nio.file.FileAlreadyExistsException kept) {
                // the first one is the one worth keeping
            } catch (IOException e) {
                LOGGER.warn("[ndidisplays] computer '{}' could not put its old drive aside: {}", name, e.toString());
            }
        }
        List<OsFile> now = new ArrayList<>();
        for (var el : o.getAsJsonArray("files")) {
            JsonObject one = el.getAsJsonObject();
            String called = one.get("name").getAsString();
            String kind = one.get("kind").getAsString();
            String data = one.get("data").getAsString();
            if (kind.equals("image")) {
                data = SharedPictures.received(data);
                if (data.isEmpty()) {
                    data = files.stream().filter(f -> f.name().equals(called) && f.kind().equals(kind))
                            .map(OsFile::data).findFirst().orElse("");
                }
            }
            now.add(new OsFile(called, kind, data));
        }
        files.clear();
        files.addAll(now);
        wallpaper = o.get("wallpaper").getAsInt();
        wallpaperUrl = SharedPictures.received(o.get("wallpaperUrl").getAsString());
        accent = o.get("accent").getAsInt();
        clock24 = o.get("clock24").getAsBoolean();
        driveShared = true;
        saveState();
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ================================================================ window shell

    enum AppKind {
        BROWSER(Icon.BROWSER, "Browser", BrowserApp::new),
        NOTEPAD(Icon.NOTES, "Notes", NotepadApp::new),
        FILES(Icon.FILES, "Files", FilesApp::new),
        PAINT(Icon.PAINT, "Paint", PaintApp::new),
        IMAGES(Icon.IMAGES, "Images", ImageViewerApp::new),
        MUSIC(Icon.MUSIC, "Music", MusicApp::new),
        NDI(Icon.MONITOR, "Monitor", NdiMonitorApp::new),
        TIMER(Icon.TIMER, "Timer", TimerApp::new),
        PROMPTER(Icon.PROMPTER, "Prompter", PrompterApp::new),
        CALCULATOR(Icon.CALCULATOR, "Calc", CalculatorApp::new),
        TERMINAL(Icon.TERMINAL, "Terminal", TerminalApp::new),
        SETTINGS(Icon.SETTINGS, "Settings", SettingsApp::new);

        final Icon icon;
        final String label;
        final Function<ComputerOS, OsApp> start;

        AppKind(Icon icon, String label, Function<ComputerOS, OsApp> start) {
            this.icon = icon;
            this.label = label;
            this.start = start;
        }
    }

    static final class OsWindow {
        final AppKind kind;
        final OsApp app;
        int x;
        int y;
        int w;
        int h;
        boolean minimized;
        boolean maximized;
        /** Covers everything, the taskbar too. */
        boolean full;
        int restoreX;
        int restoreY;
        int restoreW;
        int restoreH;

        OsWindow(AppKind kind, OsApp app) {
            this.kind = kind;
            this.app = app;
        }

        boolean contains(int px, int py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }

        int clientX() {
            return full ? 0 : x + 1;
        }

        int clientY() {
            return full ? 0 : y + TITLE;
        }

        void renderFull(GuiGraphics g, ComputerOS os, boolean idle) {
            app.draw(g, os.width, os.height, os.mouseX, os.mouseY);
            os.ui.unclipAll(g, 0);
            if (!idle) {
                os.ui.round(g, os.width - 26, 6, 20, 20, 5, os.in(os.width - 26, 6, 20, 20) ? C_RED : 0xB0202530);
                os.ui.icon(g, Icon.CLOSE, os.width - 22, 10, 12, C_TEXT);
            }
        }

        void render(GuiGraphics g, ComputerOS os, boolean under, boolean front) {
            OsUi ui = os.ui;
            if (maximized) {
                g.fill(x, y, x + w, y + h, C_WIN);
            } else {
                ui.shadow(g, x, y, w, h, front ? 16 : 9, front ? 0.65F : 0.4F);
                ui.framed(g, x, y, w, h, 6, C_BAR, front ? 0xFF4A5261 : C_EDGE);
            }
            ui.icon(g, kind.icon, x + 5, y + 3, 12, OsUi.WHITE);
            ui.text(g, app.title(), x + 21, y + 5, w - 80, front ? C_TEXT : C_DIM);
            for (int i = 0; i < 3; i++) {
                int bx = x + w - 3 - (i + 1) * 18;
                boolean hot = under && os.in(bx, y, 18, TITLE);
                if (hot) {
                    ui.round(g, bx + 1, y + 2, 16, TITLE - 4, 3.5F, i == 0 ? C_RED : C_HOT);
                }
                ui.icon(g, i == 0 ? Icon.CLOSE : i == 1 ? maximized ? Icon.RESTORE : Icon.FULL : Icon.MINUS,
                        bx + 4.5F, y + 4.5F, 9, hot || front ? C_TEXT : C_DIM);
            }
            int cw = w - 2;
            int ch = h - TITLE - 1;
            g.fill(x + 1, y + TITLE, x + w - 1, y + h - (maximized ? 0 : 5), C_WIN);
            if (!maximized) {
                ui.round(g, x + 1, y + h - 12, w - 2, 11, 5, C_WIN);
            }
            int depth = ui.clipDepth();
            ui.clip(g, x + 1, y + TITLE, cw, ch);
            g.pose().pushPose();
            g.pose().translate(clientX(), clientY(), 0);
            boolean on = under && os.mouseY >= y + TITLE && os.resizing == null && os.dragging == null;
            app.draw(g, cw, ch, on ? os.mouseX - clientX() : -1000, on ? os.mouseY - clientY() : -1000);
            g.pose().popPose();
            ui.unclipAll(g, depth);
        }
    }

    private static String initial(String name) {
        String p = "MC Computer ";
        String n = name == null ? "" : (name.startsWith(p) ? name.substring(p.length()) : name).trim();
        return n.isEmpty() ? "?" : n.substring(0, 1).toUpperCase(Locale.ROOT);
    }
}
