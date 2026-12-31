package matsukari.kizuna.client.ui;

import java.util.List;

import org.lwjgl.input.Mouse;

import matsukari.kizuna.client.Config;
import matsukari.kizuna.client.Emote;
import matsukari.kizuna.client.EmotePlayer;
import matsukari.kizuna.client.Looks;
import matsukari.kizuna.client.PlayerView;
import matsukari.kizuna.client.Wardrobe;
import net.minecraft.client.gui.GuiScreen;

/** Skins, capes and emotes, with our player trying them on. */
public final class WardrobeScreen extends KScreen {
    public static final int SKINS = 0, CAPES = 1, EMOTES = 2;
    private static final int SIDE = 76, CARD = 58, CARD_H = 84;
    private static int lastTab;

    private final Ui.Field player = field(tr("wardrobe.player_hint"), 16);
    private final Ui.Scroll scroll = new Ui.Scroll();
    private int tab;
    private boolean adding;
    private Wardrobe.Item trying, deleting;
    private boolean back;
    private float yaw = -20;
    private int dragX = -1;
    private EmotePlayer.Playing emote;
    /** Slot of the wheel that the next clicked emote goes to. */
    private int slot = -1;

    public WardrobeScreen(GuiScreen parent) { this(parent, lastTab); }

    public WardrobeScreen(GuiScreen parent, int tab) {
        super(parent, tr("wardrobe.title"));
        this.tab = tab;
    }

    @Override
    protected int maxWidth() { return 520; }

    @Override
    protected int maxHeight() { return 300; }

    @Override
    public void initGui() {
        super.initGui();
        Wardrobe.loadAccountCapes();
        Wardrobe.refresh();
    }

    @Override
    protected void content() {
        int top = y + BAR + 1, side = Math.min(150, w / 3), right = x + w - side;
        ui.rect(x + SIDE, top, 1, h - BAR - 1, Ui.LINE);
        ui.rect(right, top, 1, h - BAR - 1, Ui.LINE);
        String[] tabs = {"skins", "capes", "emotes"};
        int[] icons = {Ui.SHIRT, Ui.CAPE, Ui.SMILE};
        for (int i = 0; i < 3; i++) {
            int ty = top + 4 + i * 22;
            boolean on = tab == i;
            if (on || ui.hover(x, ty, SIDE, 20)) ui.rect(x, ty, SIDE, 20, on ? Ui.ITEM : 0xFF1E1E23);
            if (on) ui.rect(x, ty, 2, 20, Ui.ACCENT);
            ui.icon(icons[i], x + 7, ty + 4, on ? Ui.ACCENT_HOVER : Ui.DIM);
            ui.text(ui.trim(tr("wardrobe." + tabs[i]), SIDE - 26), x + 23, ty + 6, on ? Ui.TEXT : Ui.DIM);
            if (ui.clicked(x, ty, SIDE, 20)) {
                tab = lastTab = i;
                trying = null;
                slot = -1;
                scroll.toTop();
            }
        }
        int left = x + SIDE + 1, width = right - left;
        if (tab == EMOTES) emotes(left, top, width);
        else items(left, top, width);
        preview(right + 1, top, side - 1);
    }

    // ---- skins and capes ----

    private void items(int left, int top, int width) {
        boolean skins = tab == SKINS;
        if (ui.iconButton(x + w - 19, y + 3, Ui.RELOAD, tr("reload"))) Wardrobe.refresh();
        if (ui.iconButton(x + w - 38, y + 3, Ui.FOLDER, tr("folder"))) openFolder(skins ? Wardrobe.skinFolder() : Wardrobe.capeFolder());
        String add = tr(skins ? "wardrobe.add_skin" : "wardrobe.add_cape");
        int bw = ui.buttonWidth(add, true);
        if (ui.button(x + w - 42 - bw, y + 3, bw, 16, add, Ui.PLUS, Ui.ACCENT, true)) {
            if (skins) {
                adding = true;
                player.set("");
                player.focus();
            } else {
                openFolder(Wardrobe.capeFolder());
                status(tr("wardrobe.cape_help"), true);
            }
        }

        List<Wardrobe.Item> list = skins ? Wardrobe.skins() : Wardrobe.capes(), account = skins ? java.util.Collections.emptyList() : Wardrobe.accountCapes();
        int columns = Math.max(1, (width - 8) / (CARD + 6)), pad = (width - columns * (CARD + 6) + 6) / 2;
        int all = list.size() + 1, content = 8 + rows(all, columns) * (CARD_H + 6) + (account.isEmpty() ? 0 : 32 + rows(account.size(), columns) * (CARD_H + 6));
        int cy = ui.beginScroll(scroll, left, top, width, y + h - top, content) + 6;
        if (!account.isEmpty()) {
            ui.text(tr("wardrobe.account_capes"), left + pad, cy + 2, Ui.DIM);
            cy += 16;
            for (int i = 0; i < account.size(); i++) card(account.get(i), left + pad + i % columns * (CARD + 6), cy + i / columns * (CARD_H + 6));
            cy += rows(account.size(), columns) * (CARD_H + 6);
            ui.text(tr("wardrobe.mod_capes"), left + pad, cy + 2, Ui.DIM);
            cy += 16;
        }
        for (int i = 0; i < all; i++) card(i == 0 ? null : list.get(i - 1), left + pad + i % columns * (CARD + 6), cy + i / columns * (CARD_H + 6));
        ui.endScroll();
    }

    private static int rows(int n, int columns) { return (n + columns - 1) / columns; }

    /** @param i null is the skin of the account, or no cape */
    private void card(Wardrobe.Item i, int cx, int cy) {
        if (!ui.visible(cy, CARD_H)) return;
        boolean skins = tab == SKINS;
        boolean worn = i == null ? (skins ? Wardrobe.usesAccountSkin() : Wardrobe.noCape()) : skins ? Wardrobe.wearsSkin(i) : Wardrobe.wearsCape(i);
        boolean hot = ui.hover(cx, cy, CARD, CARD_H);
        ui.box(cx, cy, CARD, CARD_H, hot ? 0xFF26262C : 0xFF1E1E23, worn ? Ui.GREEN : hot || i != null && i == trying ? Ui.ACCENT : Ui.EDGE);
        String title = i == null ? tr(skins ? "wardrobe.account_skin" : "wardrobe.no_cape") : i.title;
        if (skins) {
            Looks.Look l = new Looks.Look();
            if (i == null) l = Looks.account(Looks.ownId(), mc.getSession().getUsername());
            else {
                l.skin = i.texture;
                l.slim = i.slim;
            }
            PlayerView.draw(l, cx + CARD / 2, cy + CARD_H - 17, 56, hot ? 20 : -20, 0, 0, null);
        } else if (i != null && i.texture != null) {
            capeFront(i, cx + CARD / 2 - 17, cy + 8, 34, 54);
        } else {
            ui.icon(Ui.CLOSE, cx + CARD / 2 - 6, cy + 28, Ui.DIM);
        }
        ui.text(ui.trim(title, CARD - 6), cx + 4, cy + CARD_H - 12, worn ? Ui.TEXT : Ui.DIM);
        boolean own = i != null && i.key.endsWith(".png");
        if (own) {
            if (hot || i.favorite) {
                ui.icon(i.favorite ? Ui.STAR : Ui.STAR_EMPTY, cx + 3, cy + 3, i.favorite ? Ui.GOLD : Ui.DIM);
                if (ui.clicked(cx + 2, cy + 2, 13, 13)) {
                    Wardrobe.favorite(i);
                    return;
                }
            }
            if (hot && !worn) {
                ui.icon(Ui.TRASH, cx + CARD - 15, cy + 3, ui.hover(cx + CARD - 16, cy + 2, 14, 14) ? Ui.RED : Ui.DIM);
                if (ui.clicked(cx + CARD - 16, cy + 2, 14, 14)) {
                    deleting = i;
                    return;
                }
            }
        }
        if (hot && ui.font.getStringWidth(title) > CARD - 6) ui.tooltip(title);
        if (ui.clicked(cx, cy, CARD, CARD_H)) {
            if (i == null) {
                trying = null;
                if (skins) Wardrobe.accountSkin();
                else Wardrobe.wearCape(null, this::result);
            } else {
                trying = i;
                back = !skins;
            }
        }
    }

    /** The outside of a cape: 10x16 pixels at 1,1. */
    private void capeFront(Wardrobe.Item i, int cx, int cy, int cw, int ch) {
        mc.getTextureManager().bindTexture(i.texture);
        net.minecraft.client.renderer.GlStateManager.color(1, 1, 1, 1);
        net.minecraft.client.gui.Gui.drawScaledCustomSizeModalRect(cx, cy, 1, 1, 10, 16, cw, ch, 64, 32);
    }

    private void result(String r) {
        boolean good = r.equals("uploaded") || r.equals("added") || r.startsWith("cape_") || r.equals("local_only");
        status(tr("wardrobe.result." + r), good);
    }

    // ---- emotes ----

    private void emotes(int left, int top, int width) {
        ui.text(ui.trim(tr(slot < 0 ? "wardrobe.wheel" : "wardrobe.wheel_pick"), width - 12), left + 7, top + 6, slot < 0 ? Ui.DIM : Ui.ACCENT_HOVER);
        int cell = (width - 12) / 4;
        for (int i = 0; i < 8; i++) {
            int cx = left + 6 + i % 4 * cell, cy = top + 19 + i / 4 * 19;
            Emote e = Emote.get(Config.wheel[i]);
            boolean on = i == slot, hot = ui.hover(cx, cy, cell - 3, 16);
            ui.box(cx, cy, cell - 3, 16, hot ? Ui.HOVER : Ui.ITEM, on ? Ui.ACCENT : Ui.EDGE);
            ui.centered(ui.trim(e == null ? "-" : e.title(), cell - 9), cx + (cell - 3) / 2, cy + 4, Ui.TEXT);
            if (ui.clicked(cx, cy, cell - 3, 16)) slot = on ? -1 : i;
        }
        int start = top + 62;
        ui.rect(left, start - 1, width, 1, Ui.LINE);
        List<Emote> all = Emote.list();
        int columns = Math.max(1, (width - 8) / (CARD + 6)), pad = (width - columns * (CARD + 6) + 6) / 2;
        int cy = ui.beginScroll(scroll, left, start, width, y + h - start, 8 + rows(all.size(), columns) * (CARD_H + 6)) + 6;
        Looks.Look look = Looks.own();
        for (int i = 0; i < all.size(); i++) {
            Emote e = all.get(i);
            int cx = left + pad + i % columns * (CARD + 6), ey = cy + i / columns * (CARD_H + 6);
            if (!ui.visible(ey, CARD_H)) continue;
            boolean hot = ui.hover(cx, ey, CARD, CARD_H);
            ui.box(cx, ey, CARD, CARD_H, hot ? 0xFF26262C : 0xFF1E1E23, hot ? Ui.ACCENT : Ui.EDGE);
            if (previews[i] == null || previews[i].over()) previews[i] = new EmotePlayer.Playing(e);
            PlayerView.draw(look, cx + CARD / 2, ey + CARD_H - 20, 46, -18, 0, 0, previews[i]);
            ui.text(ui.trim(e.title(), CARD - 6), cx + 4, ey + CARD_H - 12, Ui.DIM);
            if (ui.clicked(cx, ey, CARD, CARD_H)) {
                emote = new EmotePlayer.Playing(e);
                if (slot >= 0) {
                    String[] wheel = Config.wheel.clone();
                    wheel[slot] = e.id;
                    Config.set("emotes", "wheel", wheel);
                    slot = -1;
                }
            }
        }
        ui.endScroll();
    }

    private final EmotePlayer.Playing[] previews = new EmotePlayer.Playing[Emote.list().size()];

    // ---- our player ----

    private void preview(int left, int top, int width) {
        int cx = left + width / 2, bottom = y + h - 48, height = Math.min(bottom - top - 24, width * 6 / 5);
        Looks.Look l = Looks.own();
        if (trying != null) {
            if (tab == SKINS) {
                l.skin = trying.texture;
                l.slim = trying.slim;
            } else {
                l.cape = trying.texture;
            }
        }
        if (Mouse.isButtonDown(0) && (dragX >= 0 || ui.hover(left, top, width, bottom - top + 6) && !hasDialog())) {
            if (dragX >= 0) yaw += (ui.mx - dragX) * 1.6F;
            dragX = ui.mx;
        } else {
            dragX = -1;
        }
        if (emote != null && emote.over()) emote = null;
        ui.rect(left + 8, bottom + 2, width - 16, 1, Ui.LINE);
        PlayerView.draw(l, cx, bottom, height, yaw + (back ? 180 : 0), 0, 0, emote);
        if (ui.iconButton(left + width - 20, top + 4, Ui.RELOAD, tr("wardrobe.turn"))) back = !back;

        if (tab == EMOTES) {
            ui.centered(tr("wardrobe.key", net.minecraft.client.settings.GameSettings.getKeyDisplayString(matsukari.kizuna.client.ClientProxy.EMOTES.getKeyCode())), cx, y + h - 34, Ui.DIM);
            return;
        }
        if (tab == SKINS && trying != null) {
            ui.text(tr("wardrobe.slim"), left + 8, y + h - 39, Ui.DIM);
            if (ui.toggle(left + width - 30, y + h - 41, trying.slim)) Wardrobe.setSlim(trying, !trying.slim);
        }
        boolean worn = trying != null && (tab == SKINS ? Wardrobe.wearsSkin(trying) : Wardrobe.wearsCape(trying));
        String label = tr(Wardrobe.busy() ? "wardrobe.busy" : trying == null ? "wardrobe.choose" : worn ? "wardrobe.worn" : "wardrobe.wear");
        if (ui.button(left + 8, y + h - 24, width - 16, 18, label, worn ? Ui.CHECK : -1, Ui.ACCENT, trying != null && !worn && !Wardrobe.busy())) {
            if (tab == SKINS) Wardrobe.wearSkin(trying, this::result);
            else Wardrobe.wearCape(trying, this::result);
        }
    }

    // ---- dialogs ----

    @Override
    protected boolean hasDialog() { return adding || deleting != null; }

    @Override
    protected void enter(Ui.Field f) {
        if (Wardrobe.busy()) return;
        adding = false;
        Wardrobe.addFromPlayer(player.text().trim(), this::result);
    }

    @Override
    protected void dialog() {
        if (deleting != null) {
            int[] at = dialogBox(220, 70, tr("delete.title", deleting.title));
            ui.text(tr("wardrobe.delete_hint"), at[0], at[1], Ui.DIM);
            if (ui.button(at[0], at[1] + 18, 97, 18, tr("cancel"))) deleting = null;
            else if (ui.button(at[0] + 103, at[1] + 18, 97, 18, tr("delete"), Ui.TRASH, Ui.RED, true)) {
                if (trying == deleting) trying = null;
                Wardrobe.delete(deleting, tab == SKINS);
                deleting = null;
            }
            return;
        }
        int[] at = dialogBox(240, 134, tr("wardrobe.add_skin"));
        ui.text(tr("wardrobe.from_player"), at[0], at[1], Ui.DIM);
        ui.field(player, at[0], at[1] + 12, 134, 18);
        if (ui.button(at[0] + 140, at[1] + 12, 80, 18, tr("wardrobe.fetch"), Ui.PLUS, Ui.ACCENT, !player.text().trim().isEmpty() && !Wardrobe.busy())) enter(player);
        ui.text(tr("wardrobe.from_file"), at[0], at[1] + 42, Ui.DIM);
        ui.text(tr("wardrobe.from_file2"), at[0], at[1] + 53, Ui.DIM);
        if (ui.button(at[0], at[1] + 68, 134, 18, tr("folder"), Ui.FOLDER, 0, true)) openFolder(Wardrobe.skinFolder());
        if (ui.button(at[0] + 140, at[1] + 68, 80, 18, tr("done"))) {
            adding = false;
            Wardrobe.refresh();
        }
    }

    @Override
    protected boolean key(char c, int key) {
        if (key == org.lwjgl.input.Keyboard.KEY_ESCAPE && (hasDialog() || slot >= 0)) {
            adding = false;
            deleting = null;
            slot = -1;
            return true;
        }
        return false;
    }
}
