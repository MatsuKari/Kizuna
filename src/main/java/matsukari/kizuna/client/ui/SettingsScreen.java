package matsukari.kizuna.client.ui;

import matsukari.kizuna.client.ClientSocial;
import matsukari.kizuna.client.Config;
import matsukari.kizuna.net.Mqtt;
import net.minecraft.client.gui.GuiScreen;

public final class SettingsScreen extends KScreen {
    private final Ui.Scroll scroll = new Ui.Scroll();
    private final Ui.Field brokers = field("host, host", 300), stun = field("host:port, host:port", 300), turn = field("host:port", 100),
        turnUser = field(tr("settings.user"), 200), turnPassword = field(tr("settings.password"), 200);
    private int cy;

    public SettingsScreen(GuiScreen parent) {
        super(parent, tr("settings.title"));
        brokers.set(String.join(", ", Config.NETWORK.brokers));
        stun.set(String.join(", ", Config.NETWORK.stun));
        turn.set(Config.NETWORK.turn);
        turnUser.set(Config.NETWORK.turnUser);
        turnPassword.set(Config.NETWORK.turnPassword);
    }

    @Override
    protected int maxWidth() { return 400; }

    private void heading(String key) {
        ui.text(tr("settings." + key), x + 10, cy + 8, Ui.ACCENT_HOVER);
        cy += 21;
    }

    private void option(String category, String key, boolean on) {
        ui.text(ui.trim(tr("settings." + key), w - 60), x + 10, cy + 2, Ui.TEXT);
        if (ui.toggle(x + w - 38, cy, on)) {
            Config.set(category, key, !on);
            if (key.equals("invisible") && ClientSocial.get() != null) ClientSocial.get().refresh();
        }
        cy += 17;
    }

    private void field(String key, Ui.Field f) {
        ui.text(tr("settings." + key), x + 10, cy, Ui.DIM);
        ui.field(f, x + 10, cy + 11, w - 26, 17);
        cy += 33;
    }

    @Override
    protected void content() {
        int top = y + BAR + 1;
        cy = ui.beginScroll(scroll, x, top, w, y + h - top, 454);
        heading("menus");
        option("menu", "menuPlayer", Config.menuPlayer);
        option("menu", "menuButtons", Config.menuButtons);
        heading("game");
        option("emotes", "emoteCamera", Config.emoteCamera);
        option("emotes", "showEmotes", Config.showEmotes);
        option("looks", "showLooks", Config.showLooks);
        option("notifications", "notifications", Config.notifications);
        option("notifications", "screenshotPreview", Config.screenshotPreview);
        heading("network");
        option("network", "invisible", Config.NETWORK.invisible);
        field("brokers", brokers);
        if (ClientSocial.get() != null) {
            for (Mqtt m : ClientSocial.get().brokers()) {
                ui.rect(x + 12, cy, 5, 5, m.isConnected() ? Ui.GREEN : Ui.RED);
                ui.text(ui.trim(m.address() + (m.isConnected() || m.lastError().isEmpty() ? "" : ": " + m.lastError()), w - 50), x + 22, cy - 2, Ui.DIM);
                cy += 11;
            }
        }
        cy += 4;
        field("stun", stun);
        field("turn", turn);
        ui.field(turnUser, x + 10, cy, (w - 32) / 2, 17);
        ui.field(turnPassword, x + 16 + (w - 32) / 2, cy, (w - 32) / 2, 17);
        cy += 26;
        if (ui.button(x + 10, cy, 120, 18, tr("settings.apply"), Ui.CHECK, Ui.ACCENT, true)) {
            Config.set("network", "brokers", split(brokers));
            Config.set("network", "stun", split(stun));
            Config.set("network", "turn", turn.text().trim());
            Config.set("network", "turnUser", turnUser.text().trim());
            Config.set("network", "turnPassword", turnPassword.text());
            if (ClientSocial.get() != null) ClientSocial.get().reconnect();
            status(tr("settings.applied"), true);
        }
        ui.endScroll();
    }

    private static String[] split(Ui.Field f) {
        return java.util.Arrays.stream(f.text().split("[,\\s]+")).filter(s -> !s.isEmpty()).toArray(String[]::new);
    }
}
