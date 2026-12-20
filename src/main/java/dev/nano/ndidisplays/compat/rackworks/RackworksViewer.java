package dev.nano.ndidisplays.compat.rackworks;

import com.rackworks.api.client.AddonOsApps;
import com.rackworks.client.computing.AppView;
import com.rackworks.client.computing.OsApp;
import com.rackworks.client.computing.OsContext;
import com.rackworks.client.computing.ui.Gfx;
import com.rackworks.client.computing.ui.ListView;
import dev.nano.ndidisplays.client.computer.VideoPicture;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;

import java.util.ArrayList;
import java.util.List;

/** "NDI Monitor" on RackWorks' laptop and tablet: any source on the network, live. */
final class RackworksViewer implements OsApp {

    private static final int SIDE = 132;

    static void register() {
        AddonOsApps.register(new RackworksViewer());
    }

    @Override
    public String id() {
        return "ndidisplays.monitor";
    }

    @Override
    public String title() {
        return "NDI Monitor";
    }

    @Override
    public String icon() {
        return "signal";
    }

    @Override
    public int colour() {
        return 0xFFE0454B;
    }

    @Override
    public boolean wide() {
        return true;
    }

    @Override
    public String about() {
        return "Watch any NDI source: cameras, switchers, OBS";
    }

    @Override
    public AppView open(OsContext ctx) {
        return new View(this, ctx);
    }

    private static final class View extends AppView {

        private String source = "";
        private List<String> names = List.of();
        private ListView list;

        View(OsApp app, OsContext ctx) {
            super(app, ctx);
        }

        @Override
        protected void build() {
            list = new ListView();
            list.place(x + 4, y + 4, SIDE - 8, h - 8);
            list.empty = "No sources found";
            list.onPick = i -> source = names.get(i);
            add(list);
            names = List.of();
        }

        @Override
        protected void draw(Gfx g, int mx, int my) {
            List<String> now = new ArrayList<>(NdiManager.getSourceNames());
            if (!now.equals(names) || list.rows.size() != now.size()) {
                names = now;
                list.rows.clear();
                for (String name : now) {
                    int open = name.indexOf('(');
                    list.rows.add(new ListView.Row(open > 0 && name.endsWith(")")
                            ? name.substring(open + 1, name.length() - 1) : name, null, null, 0));
                }
            }
            list.selected = names.indexOf(source);
            g.fill(x + SIDE, y, x + w, y + h, 0xFF000000);
            NdiStream stream = source.isEmpty() ? null : NdiManager.acquire(source);
            if (stream != null) {
                stream.uploadIfNeeded();
            }
            if (stream != null && stream.getTextureId() != 0) {
                VideoPicture.fit(g.g, stream.getTextureId(),
                        stream.getVideoWidth() / (float) Math.max(1, stream.getVideoHeight()), x + SIDE, y, w - SIDE, h);
            } else {
                g.centred(source.isEmpty() ? "Pick a source" : "No signal", x + (SIDE + w) / 2, y + h / 2 - 4, 0xFF8A929C);
            }
        }
    }
}
