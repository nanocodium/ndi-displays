package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.client.ndi.NdiManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The terminal: a scrollback, a prompt, and commands that actually do things on this machine. */
class TerminalApp extends OsApp {

    private final List<String> lines = new ArrayList<>();
    private final OsField input = new OsField("", this::enter);
    private final List<String> history = new ArrayList<>();
    private int recalled;
    private int scroll;

    TerminalApp(ComputerOS os) {
        super(os);
        lines.add("Stage OS on " + os.name);
        lines.add("Type help for commands.");
    }

    @Override
    String title() {
        return "Terminal";
    }

    @Override
    int preferredW() {
        return 280;
    }

    @Override
    int preferredH() {
        return 170;
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        focus = input;
        g.fill(0, 0, w, h, 0xFF0D1015);
        int visible = (h - 20) / 11;
        int first = Math.max(0, lines.size() - visible - scroll);
        int y = 5;
        for (int i = first; i < Math.min(lines.size(), first + visible); i++) {
            boolean typed = lines.get(i).startsWith("$ ");
            ui.text(g, lines.get(i), 6, y, w - 12, typed ? ComputerOS.C_TEXT : 0xFF9FB4C8);
            y += 11;
        }
        ui.text(g, "$", 6, y + 1, ComputerOS.lighter(os.accent()));
        input.draw(g, ui, 15, y + 1, w - 22, true, "");
    }

    private void println(String s) {
        lines.add(s);
        scroll = 0;
    }

    private void run(String cmd) {
        println("$ " + cmd);
        String[] parts = cmd.trim().split("\\s+", 2);
        String c = parts[0].toLowerCase(Locale.ROOT);
        String arg = parts.length > 1 ? parts[1] : "";
        switch (c) {
            case "" -> {
            }
            case "help" -> {
                println("help, echo <text>, date, name, sysinfo, clear");
                println("sources, files, cat <file>, open <app>, play <1-" + ComputerOS.DISCS.length + ">, stop");
            }
            case "echo" -> println(arg);
            case "date" -> println(LocalDateTime.now().toString());
            case "name" -> println(os.name);
            case "sources" -> {
                List<String> names = NdiManager.getSourceNames();
                if (names.isEmpty()) {
                    println("(no NDI sources found)");
                } else {
                    names.forEach(this::println);
                }
            }
            case "files" -> {
                if (os.files.isEmpty()) {
                    println("(empty drive)");
                } else {
                    os.files.forEach(f -> println(f.name() + "  [" + f.kind() + "]"));
                }
            }
            case "open" -> {
                for (ComputerOS.AppKind k : ComputerOS.AppKind.values()) {
                    if (k.label.toLowerCase(Locale.ROOT).startsWith(arg.toLowerCase(Locale.ROOT))
                            && !arg.isEmpty()) {
                        os.open(k);
                        println("launched " + k.label);
                        return;
                    }
                }
                println("unknown app — apps: " + appList());
            }
            case "sysinfo" -> {
                println(os.name + " @ " + os.pos.toShortString());
                println("display " + os.width + "x" + os.height + " (logical)");
                println("drive: " + os.files.size() + " file(s)");
                println("system: Stage OS");
            }
            case "cat" -> os.files.stream().filter(f -> f.name().equals(arg)).findFirst().ifPresentOrElse(f -> {
                for (String line : f.data().split("\n")) {
                    println(line);
                }
            }, () -> println("no such file"));
            case "play" -> {
                int n = arg.matches("\\d{1,2}") ? Integer.parseInt(arg) : 0;
                if (n < 1 || n > ComputerOS.DISCS.length) {
                    println("play a number from 1 to " + ComputerOS.DISCS.length);
                } else {
                    os.playDisc(n - 1);
                    println("playing " + ComputerOS.DISCS[n - 1][0]);
                }
            }
            case "stop" -> os.stopDisc();
            case "clear" -> {
                lines.clear();
                scroll = 0;
            }
            default -> println(c + ": command not found (try: help)");
        }
    }

    private String appList() {
        StringBuilder sb = new StringBuilder();
        for (ComputerOS.AppKind k : ComputerOS.AppKind.values()) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(k.label.toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private void enter() {
        String typed = input.get();
        if (!typed.isBlank()) {
            history.add(typed);
        }
        recalled = history.size();
        input.set("");
        run(typed);
    }

    @Override
    void keyDown(int key, int mods) {
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            recalled = ComputerOS.clamp(recalled + (key == GLFW.GLFW_KEY_UP ? -1 : 1), 0, history.size());
            input.set(recalled < history.size() ? history.get(recalled) : "");
        } else {
            super.keyDown(key, mods);
        }
    }

    @Override
    void scroll(double amount) {
        scroll = ComputerOS.clamp(scroll + (int) Math.signum(amount) * 3, 0,
                Math.max(0, lines.size() - 3));
    }

    @Override
    OsField[] fields() {
        return new OsField[]{input};
    }

    @Override
    void save(JsonObject to) {
        JsonArray all = new JsonArray();
        lines.subList(Math.max(0, lines.size() - 300), lines.size()).forEach(all::add);
        to.add("lines", all);
        to.addProperty("scroll", scroll);
    }

    @Override
    void load(JsonObject from, long shift) {
        lines.clear();
        from.getAsJsonArray("lines").forEach(l -> lines.add(l.getAsString()));
        scroll = ComputerOS.clamp(from.get("scroll").getAsInt(), 0, lines.size());
    }
}
