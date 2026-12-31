package matsukari.kizuna.client.ui;

import matsukari.kizuna.client.ClientSocial;
import matsukari.kizuna.client.Looks;
import matsukari.kizuna.client.PlayerView;
import matsukari.kizuna.net.Friend;
import matsukari.kizuna.net.Tunnel;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

/** The few seconds it takes to reach the computer of a friend. */
public final class JoinScreen extends KScreen {
    private final Friend friend;
    private String step = tr("join.gathering"), error, help;
    private boolean started, left;

    public JoinScreen(GuiScreen parent, Friend friend) {
        super(parent, tr("join.title", friend.displayName()));
        this.friend = friend;
    }

    @Override
    protected int maxWidth() { return 320; }

    @Override
    protected int maxHeight() { return 170; }

    @Override
    public void initGui() {
        super.initGui();
        if (!started) start();
    }

    private void start() {
        started = true;
        error = help = null;
        ClientSocial.join(friend, s -> step = I18n.format(s), port -> {
            if (left) {
                Tunnel t = ClientSocial.get().joined();
                if (t != null) t.close();
                return;
            }
            ClientSocial.connect("127.0.0.1:" + port, friend.detail.isEmpty() ? friend.displayName() : friend.detail);
        }, e -> {
            error = I18n.format(e);
            help = I18n.hasKey(e + ".help") ? I18n.format(e + ".help") : null;
        });
    }

    @Override
    protected void back() {
        left = true;
        super.back();
    }

    @Override
    protected void content() {
        Looks.Look look = SocialScreen.lookOf(friend);
        PlayerView.draw(look, x + 48, y + h - 18, 104, -18, 0, 0, null);
        int left = x + 96, width = w - 106;
        if (error == null) {
            ui.text(ui.trim(step, width), left, y + 60, Ui.TEXT);
            int at = (int) (System.currentTimeMillis() / 4 % (width + 40)) - 40;
            ui.rect(left, y + 76, width, 3, Ui.ITEM);
            ui.rect(left + Math.max(0, at), y + 76, Math.min(width, at + 40) - Math.max(0, at), 3, Ui.ACCENT);
            return;
        }
        int cy = y + 34;
        for (String l : ui.font.listFormattedStringToWidth(error, width)) {
            ui.text(l, left, cy, 0xFFFF7A83);
            cy += 10;
        }
        cy += 5;
        if (help != null) {
            for (String l : ui.font.listFormattedStringToWidth(help, width)) {
                ui.text(l, left, cy, Ui.DIM);
                cy += 10;
            }
        }
        if (ui.button(left, y + h - 28, 90, 18, tr("join.again"), Ui.RELOAD, Ui.ACCENT, true)) start();
    }
}
