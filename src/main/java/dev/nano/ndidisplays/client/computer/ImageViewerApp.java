package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The image viewer: type or paste a URL (or open a saved painting from Files), and the picture is
 * fetched off-thread and shown whole. Save files the URL on the drive.
 */
class ImageViewerApp extends OsApp {

    private final OsField url = new OsField("", this::load);
    private OsPicture picture;

    ImageViewerApp(ComputerOS os) {
        super(os);
        focus = url;
    }

    @Override
    String title() {
        return picture != null && picture.ready() ? "Images: " + picture.status() : "Images";
    }

    @Override
    int preferredW() {
        return 340;
    }

    @Override
    int preferredH() {
        return 210;
    }

    void show(String address) {
        if (address.startsWith("data:")) { // a picture with no address worth reading
            url.set("");
            close();
            picture = new OsPicture(address);
            focus = null;
        } else {
            url.set(address);
            load();
        }
    }

    private void load() {
        close();
        String address = OsPicture.normalize(url.get());
        if (!address.equals(url.get())) {
            url.set(address); // show the file:/// form the path became
        }
        if (!address.isEmpty()) {
            picture = new OsPicture(address);
            focus = null;
        }
    }

    @Override
    void onClose() {
        close();
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        boolean full = os.isFull(this);
        int top = full ? 0 : 21;
        g.fill(0, 0, w, h, full ? 0xFF000000 : 0xFF121419);
        if (picture != null && picture.ready()) {
            OsUi.whole(g, picture.texture(), picture.aspect(), 0, top, w, h - top);
        } else {
            ui.icon(g, Icon.PICTURE, w / 2.0F - 16, h / 2.0F - 14, 32, 0x90FFFFFF);
            ui.centred(g, ui.fit(picture == null ? "Paste the address of a picture above" : picture.status(), w - 12),
                    w / 2, h / 2 + 24, ComputerOS.C_DIM);
        }
        if (full) {
            return;
        }
        toolbar(g, w);
        field(g, url, 4, 3, w - 158, "https://…");
        button(g, w - 150, 3, 34, 14, "Open", true, this::load);
        button(g, w - 112, 3, 34, 14, "Save", false, this::save);
        button(g, w - 74, 3, 50, 14, "Wallpaper", false, () -> {
            if (picture != null && picture.ready()) {
                os.wallpaperUrl = picture.url;
                os.wallpaper = -1;
                os.saveState();
                os.notify("Set as wallpaper");
            }
        });
        iconButton(g, w - 20, 2, 16, Icon.FULL, false, () -> os.toggleFull(this));
    }

    private void save() {
        String address = picture != null && picture.url.startsWith("data:") ? picture.url : url.get().trim();
        if (address.isEmpty()) {
            return;
        }
        if (address.startsWith("data:")) {
            os.saveFile("picture", "image", address);
            os.notify("Saved to Files");
            return;
        }
        String name = address.substring(address.lastIndexOf('/') + 1).replaceAll("[?#].*", "").replaceAll("[^A-Za-z0-9._-]", "_");
        os.saveFile(name.isEmpty() ? "picture" : name, "image", address);
        os.notify("Saved to Files");
    }

    @Override
    OsField[] fields() {
        return new OsField[]{url};
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("picture", picture == null ? "" : SharedPictures.share(picture.url));
    }

    @Override
    void load(JsonObject from, long shift) {
        String address = SharedPictures.received(from.get("picture").getAsString());
        if (address.isEmpty()) {
            close();
        } else if (picture == null || !picture.url.equals(address)) {
            close();
            picture = new OsPicture(address);
        }
    }

    private void close() {
        if (picture != null) {
            picture.close();
            picture = null;
        }
    }
}
