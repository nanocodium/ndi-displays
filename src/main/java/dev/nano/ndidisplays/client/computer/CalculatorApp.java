package dev.nano.ndidisplays.client.computer;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** A pocket calculator. */
class CalculatorApp extends OsApp {

    private static final String KEYS = "C±%/789×456-123+0.⌫=";

    private String shown = "0";
    private BigDecimal kept;
    private char pending;
    /** The next digit starts a new number. */
    private boolean fresh = true;

    CalculatorApp(ComputerOS os) {
        super(os);
    }

    @Override
    String title() {
        return "Calculator";
    }

    @Override
    int preferredW() {
        return 150;
    }

    @Override
    int preferredH() {
        return 190;
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        if (pending != 0 && kept != null) {
            String before = text(kept) + " " + pending;
            ui.text(g, before, w - 8 - ui.font.width(before), 5, ComputerOS.C_DIM);
        }
        int scale = ui.bigWidth(shown, 3) <= w - 16 ? 3 : ui.bigWidth(shown, 2) <= w - 16 ? 2 : 1;
        ui.big(g, shown, w - 8 - ui.bigWidth(shown, scale), 42 - 9 * scale, scale, ComputerOS.C_TEXT);
        int kw = (w - 8 - 12) / 4;
        int kh = (h - 50 - 4 - 16) / 5;
        for (int i = 0; i < KEYS.length(); i++) {
            char key = KEYS.charAt(i);
            int x = 4 + i % 4 * (kw + 4);
            int y = 50 + i / 4 * (kh + 4);
            boolean hot = over(x, y, kw, kh);
            ui.round(g, x, y, kw, kh, 5, key == '=' ? os.accent() : hot ? ComputerOS.C_HOT
                    : Character.isDigit(key) || key == '.' ? ComputerOS.C_KEY : 0xFF2B303A);
            ui.centred(g, key == '⌫' ? "Del" : String.valueOf(key), x + kw / 2, y + kh / 2 - 4, ComputerOS.C_TEXT);
            hit(x, y, kw, kh, () -> press(key));
        }
    }

    private void press(char key) {
        if (shown.equals("Error") && key != 'C') {
            press('C');
        }
        if (Character.isDigit(key)) {
            shown = fresh || shown.equals("0") ? String.valueOf(key) : shown.length() < 15 ? shown + key : shown;
            fresh = false;
            return;
        }
        switch (key) {
            case '.' -> {
                shown = fresh ? "0." : shown.contains(".") ? shown : shown + ".";
                fresh = false;
            }
            case 'C' -> {
                shown = "0";
                kept = null;
                pending = 0;
                fresh = true;
            }
            case '⌫' -> shown = fresh || shown.length() < 2 || shown.length() == 2 && shown.startsWith("-")
                    ? "0" : shown.substring(0, shown.length() - 1);
            case '±' -> shown = text(new BigDecimal(shown).negate());
            case '%' -> shown = text(new BigDecimal(shown).movePointLeft(2));
            default -> {
                BigDecimal now = new BigDecimal(shown);
                if (pending != 0 && kept != null && !fresh) {
                    if (pending == '/' && now.signum() == 0) {
                        press('C');
                        shown = "Error";
                        return;
                    }
                    now = switch (pending) {
                        case '+' -> kept.add(now);
                        case '-' -> kept.subtract(now);
                        case '×' -> kept.multiply(now);
                        default -> kept.divide(now, MathContext.DECIMAL64);
                    };
                    shown = text(now);
                }
                kept = now;
                pending = key == '=' ? 0 : key;
                fresh = true;
            }
        }
    }

    private static String text(BigDecimal n) {
        BigDecimal rounded = n.round(new MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros();
        return Math.abs(rounded.precision() - rounded.scale()) > 14 ? rounded.toString() : rounded.toPlainString();
    }

    @Override
    void keyDown(int key, int mods) {
        switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> press('=');
            case GLFW.GLFW_KEY_BACKSPACE -> press('⌫');
            case GLFW.GLFW_KEY_DELETE -> press('C');
            default -> {
            }
        }
    }

    @Override
    void charTyped(char c) {
        char key = c == '*' || c == 'x' ? '×' : c == ',' ? '.' : c == 'c' ? 'C' : c;
        if (KEYS.indexOf(key) >= 0) {
            press(key);
        }
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("shown", shown);
        to.addProperty("kept", kept == null ? "" : kept.toString());
        to.addProperty("pending", String.valueOf(pending));
        to.addProperty("fresh", fresh);
    }

    @Override
    void load(JsonObject from, long shift) {
        String number = from.get("shown").getAsString();
        if (!number.equals("Error")) {
            new BigDecimal(number); // refuses anything it could not count on with
        }
        shown = number;
        String before = from.get("kept").getAsString();
        kept = before.isEmpty() ? null : new BigDecimal(before);
        pending = from.get("pending").getAsString().charAt(0);
        fresh = from.get("fresh").getAsBoolean();
    }
}
