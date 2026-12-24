package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.client.web.WebBrowsers;
import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The web browser: a native OS window hosting an embedded Chromium surface — the OS stays the
 * mod's own renderer, Chromium is just a program it runs, the way a real OS runs one. Requires
 * the MCEF companion mod; without it the window says so instead of pretending.
 *
 * The page renders at a fixed internal resolution and is scaled into the window; clicks and keys
 * are mapped through the same scale, so the cursor lands where it points at any window size.
 */
class BrowserApp extends OsApp {

    private static final int BAR_H = 21;

    private final OsField address = new OsField("https://duckduckgo.com/", this::go);
    /** What was last gone to; pages followed from there are not known here. */
    private String page = address.get();
    private boolean navigate = true;
    private int viewW = 1;
    private int viewH = 1;
    /** Chromium's surface size follows the window (at output sharpness), debounced so a drag
     * resize does not storm the render process with reallocation on every frame. */
    private int wantW = 854;
    private int wantH = 480;
    private long wantSince;

    BrowserApp(ComputerOS os) {
        super(os);
    }

    @Override
    String title() {
        return "Browser";
    }

    @Override
    int preferredW() {
        return 440;
    }

    @Override
    int preferredH() {
        return 264;
    }

    private WebBrowsers.Session session() {
        // Keyed by the computer's own block position: one Chromium per machine, closed with it.
        WebBrowsers.Session s = WebBrowsers.peek(os.pos);
        if (s == null && navigate) {
            s = WebBrowsers.session(os.pos, page, wantW, wantH,
                    os.mc.level == null ? 0L : os.mc.level.getGameTime());
            navigate = false;
        }
        return s;
    }

    /** Track the window size; once it has been stable briefly, resize Chromium to match. */
    private void trackSize() {
        int dw = Math.max(320, viewW * os.pixelScale);
        int dh = Math.max(180, viewH * os.pixelScale);
        long now = System.currentTimeMillis();
        if (Math.abs(dw - wantW) > 4 || Math.abs(dh - wantH) > 4) {
            wantW = dw;
            wantH = dh;
            wantSince = now;
            return;
        }
        WebBrowsers.Session s = WebBrowsers.peek(os.pos);
        if (s != null && now - wantSince > 300L
                && (s.width() != wantW || s.height() != wantH)) {
            WebBrowsers.session(os.pos, page, wantW, wantH,
                    os.mc.level == null ? 0L : os.mc.level.getGameTime());
        }
    }

    private void go() {
        String typed = address.get().trim();
        if (!typed.isEmpty() && !typed.contains("://")) {
            typed = typed.contains(".") && !typed.contains(" ")
                    ? "https://" + typed
                    : "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(typed,
                            java.nio.charset.StandardCharsets.UTF_8);
            address.set(typed);
        }
        page = typed;
        WebBrowsers.Session s = WebBrowsers.session(os.pos, typed, wantW, wantH,
                os.mc.level == null ? 0L : os.mc.level.getGameTime());
        if (s != null) {
            WebBrowsers.reload(s);
        }
        focus = null;
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        viewW = w;
        viewH = h - BAR_H;
        trackSize();
        toolbar(g, w);
        iconButton(g, 3, 2, 16, Icon.LEFT, false, () -> WebBrowsers.back(WebBrowsers.peek(os.pos)));
        iconButton(g, 20, 2, 16, Icon.RIGHT, false, () -> WebBrowsers.forward(WebBrowsers.peek(os.pos)));
        iconButton(g, 37, 2, 16, Icon.RELOAD, false, this::go);
        field(g, address, 57, 3, w - 92, "Search or type an address");
        hit(57, 3, w - 92, 14, () -> {
            boolean already = focus == address;
            focus = address;
            if (already) {
                address.click(ui, mx - 62);
            } else {
                address.selectAll();
            }
        });
        button(g, w - 31, 3, 27, 14, "Go", true, this::go);

        if (!WebBrowsers.available()) {
            ui.icon(g, Icon.BROWSER, w / 2.0F - 20, h / 2.0F - 26, 40, 0x90FFFFFF);
            ui.centred(g, "The browser needs the MCEF mod", w / 2, h / 2 + 22, ComputerOS.C_TEXT);
            ui.centred(g, "Everything else on this computer works without it.", w / 2, h / 2 + 34, ComputerOS.C_DIM);
            return;
        }
        WebBrowsers.Session s = session();
        int tex = s == null ? 0 : s.textureId();
        if (tex != 0) {
            OsUi.picture(g, tex, 0, BAR_H, w, viewH); // Chromium's image is top-down
        } else {
            ui.centred(g, "Loading…", w / 2, h / 2, ComputerOS.C_DIM);
        }
    }

    private int pageX(int x) {
        WebBrowsers.Session s = WebBrowsers.peek(os.pos);
        return x * (s == null ? wantW : s.width()) / Math.max(1, viewW);
    }

    private int pageY(int y) {
        WebBrowsers.Session s = WebBrowsers.peek(os.pos);
        return (y - BAR_H) * (s == null ? wantH : s.height()) / Math.max(1, viewH);
    }

    private static int cefButton(int b) {
        return switch (b) {
            case 1 -> 2;
            case 2 -> 1;
            default -> 0;
        };
    }

    @Override
    void mouseDown(int x, int y, int button) {
        if (y < BAR_H) {
            return;
        }
        WebBrowsers.Session s = session();
        if (s != null) {
            WebBrowsers.mouseMove(s, pageX(x), pageY(y));
            WebBrowsers.mouseDown(s, pageX(x), pageY(y), cefButton(button));
        }
    }

    @Override
    void mouseUp(int x, int y, int button) {
        if (y < BAR_H) {
            return;
        }
        WebBrowsers.Session s = session();
        if (s != null) {
            WebBrowsers.mouseUp(s, pageX(x), pageY(y), cefButton(button));
        }
    }

    @Override
    void mouseMove(int x, int y) {
        if (y < BAR_H) {
            return;
        }
        WebBrowsers.Session s = WebBrowsers.peek(os.pos);
        if (s != null) {
            WebBrowsers.mouseMove(s, pageX(x), pageY(y));
        }
    }

    @Override
    void scroll(double amount) {
        WebBrowsers.Session s = WebBrowsers.peek(os.pos);
        if (s != null) {
            WebBrowsers.scroll(s, s.width() / 2, s.height() / 2, amount);
        }
    }

    @Override
    void keyDown(int key, int mods) {
        if (focus != null) {
            super.keyDown(key, mods);
            return;
        }
        WebBrowsers.Session s = WebBrowsers.peek(os.pos);
        if (s != null) {
            WebBrowsers.keyDown(s, key, mods);
            WebBrowsers.keyUp(s, key, mods);
        }
    }

    @Override
    void charTyped(char c) {
        if (focus != null) {
            super.charTyped(c);
            return;
        }
        WebBrowsers.Session s = WebBrowsers.peek(os.pos);
        if (s != null) {
            WebBrowsers.charTyped(s, c, 0);
        }
    }

    @Override
    void onClose() {
        WebBrowsers.close(os.pos);
    }

    @Override
    OsField[] fields() {
        return new OsField[]{address};
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("page", page);
    }

    @Override
    void load(JsonObject from, long shift) {
        String to = from.get("page").getAsString();
        // a page on the web only, never a file on this disk
        if ((to.startsWith("https://") || to.startsWith("http://")) && !to.equals(page)) {
            page = to;
            if (WebBrowsers.peek(os.pos) == null) {
                navigate = true;
            } else {
                WebBrowsers.session(os.pos, page, wantW, wantH, os.mc.level == null ? 0L : os.mc.level.getGameTime());
            }
        }
    }
}
