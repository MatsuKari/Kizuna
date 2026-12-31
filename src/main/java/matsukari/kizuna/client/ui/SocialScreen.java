package matsukari.kizuna.client.ui;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import matsukari.kizuna.client.ClientSocial;
import matsukari.kizuna.client.Looks;
import matsukari.kizuna.net.Friend;
import matsukari.kizuna.net.Friend.Relation;
import matsukari.kizuna.net.Social;
import net.minecraft.client.gui.GuiScreen;

/** Friends on the left, the chosen one on the right. */
public final class SocialScreen extends KScreen {
    private static final int SIDE = 150;
    private static String selected;

    private final Ui.Field message = field(tr("social.message"), Social.MAX_TEXT), code = field("XXXX-XXXX-XXXX-XXXX", 24);
    private final Ui.Scroll list = new Ui.Scroll(), chat = new Ui.Scroll();
    private boolean adding, removing;
    private String shown = "";

    public SocialScreen(GuiScreen parent) {
        super(parent, tr("social.title"));
        chat.stick = true;
    }

    /** Is the chat with this friend open? Then there is no need for a notification. */
    public static boolean isReading(Friend f) {
        return game().currentScreen instanceof SocialScreen && f.id.equals(selected);
    }

    public static Looks.Look lookOf(Friend f) {
        try {
            return Looks.account(UUID.fromString(f.uuid), f.name);
        } catch (IllegalArgumentException e) {
            return Looks.account(new UUID(0, f.id.hashCode()), f.displayName());
        }
    }

    static String statusOf(Friend f) {
        if (f.relation == Relation.OUTGOING) return tr("social.waiting");
        if (f.relation == Relation.INCOMING) return tr("social.wants");
        if (f.relation == Relation.BLOCKED) return tr("social.blocked");
        if (!f.online) return tr("social.offline");
        switch (f.status) {
            case "host": return tr("social.hosting", f.detail);
            case "single": return tr("social.single");
            case "multi": return f.detail.isEmpty() ? tr("social.multi") : tr("social.hosting", f.detail);
            default: return tr("social.menu");
        }
    }

    @Override
    protected void content() {
        Social s = ClientSocial.get();
        if (s == null) {
            ui.centered(tr("social.broken"), x + w / 2, y + h / 2, Ui.DIM);
            return;
        }
        ui.rect(x + SIDE, y + BAR, 1, h - BAR, Ui.LINE);
        boolean online = s.isOnline();
        ui.rect(x + SIDE - 28, y + 9, 5, 5, online ? Ui.GREEN : Ui.RED);
        if (ui.hover(x + SIDE - 32, y + 4, 12, 14)) ui.tooltip(tr(online ? "social.connected" : "social.connecting"));
        if (ui.button(x + SIDE - 19, y + 3, 16, 16, null, Ui.PLUS, Ui.ACCENT, true)) {
            adding = true;
            code.set("");
            code.focus();
        }

        List<Friend> all = s.list();
        int top = y + BAR + 1, bottom = y + h - 30;
        int cy = ui.beginScroll(list, x, top, SIDE, bottom - top, all.size() * 28);
        for (Friend f : all) {
            if (ui.visible(cy, 28)) row(f, cy);
            cy += 28;
        }
        ui.endScroll();
        if (all.isEmpty()) {
            ui.centered(tr("social.empty"), x + SIDE / 2, top + 30, Ui.DIM);
            ui.centered(tr("social.empty2"), x + SIDE / 2, top + 42, Ui.DIM);
        }
        ui.rect(x, bottom, SIDE, 1, Ui.LINE);
        ui.text(tr("social.your_code"), x + 6, bottom + 5, Ui.DIM);
        ui.text(s.code(), x + 6, bottom + 17, Ui.TEXT);
        if (ui.iconButton(x + SIDE - 20, bottom + 7, Ui.COPY, tr("social.copy"))) {
            setClipboardString(s.code());
            status(tr("social.copied"), true);
        }

        Friend f = selected == null ? null : s.get(selected);
        if (f == null) {
            ui.icon(Ui.CHAT, x + SIDE + (w - SIDE) / 2 - 6, y + h / 2 - 12, Ui.DIM);
            ui.centered(tr("social.choose"), x + SIDE + (w - SIDE) / 2, y + h / 2 + 6, Ui.DIM);
        } else {
            details(s, f);
        }
    }

    private void row(Friend f, int cy) {
        boolean on = f.id.equals(selected);
        if (on || ui.hover(x, cy, SIDE, 28)) ui.rect(x, cy, SIDE, 28, on ? Ui.ITEM : 0xFF1E1E23);
        if (on) ui.rect(x, cy, 2, 28, Ui.ACCENT);
        ui.face(lookOf(f), x + 7, cy + 6, 16);
        if (!f.online) ui.rect(x + 7, cy + 6, 16, 16, 0x9017171A);
        ui.rect(x + 19, cy + 18, 6, 6, Ui.PANEL);
        ui.rect(x + 20, cy + 19, 4, 4, f.online ? Ui.GREEN : 0xFF5A5A64);
        int badge = f.unread > 0 || f.invitedMe || f.relation == Relation.INCOMING ? 16 : 0;
        ui.text(ui.trim(f.displayName(), SIDE - 38 - badge), x + 30, cy + 5, f.online ? Ui.TEXT : 0xFFB9B9C2);
        ui.text(ui.trim(statusOf(f), SIDE - 38 - badge), x + 30, cy + 16, Ui.DIM);
        if (badge > 0) {
            ui.rect(x + SIDE - 20, cy + 8, 11, 11, f.unread > 0 ? Ui.RED : Ui.ACCENT);
            ui.centered(f.unread > 9 ? "9" : f.unread > 0 ? "" + f.unread : "!", x + SIDE - 14, cy + 10, 0xFFFFFFFF);
        }
        if (ui.clicked(x, cy, SIDE, 28)) selected = f.id;
    }

    private void details(Social s, Friend f) {
        int left = x + SIDE + 1, width = w - SIDE - 1, right = x + w - 3;
        ui.face(lookOf(f), left + 6, y + 5, 12);
        if (ui.iconButton(right - 16, y + 3, Ui.TRASH, tr("social.remove"))) removing = true;
        int edge = right - 20;
        if (f.relation == Relation.FRIEND && f.online) {
            if (f.joinable && !s.isWith(f)) {
                int bw = ui.buttonWidth(tr("social.join"), true);
                if (ui.button(edge - bw, y + 3, bw, 16, tr("social.join"), Ui.JOIN, Ui.GREEN, true)) mc.displayGuiScreen(new JoinScreen(this, f));
                edge -= bw + 4;
            } else if (f.invitedMe && f.inviteServer != null) {
                int bw = ui.buttonWidth(tr("social.join"), true);
                if (ui.hover(edge - bw, y + 3, bw, 16)) ui.tooltip(f.inviteServer);
                if (ui.button(edge - bw, y + 3, bw, 16, tr("social.join"), Ui.JOIN, Ui.GREEN, true)) {
                    f.invitedMe = false;
                    ClientSocial.connect(f.inviteServer, f.inviteServer);
                    return;
                }
                edge -= bw + 4;
            }
            String server = ClientSocial.serverAddress();
            if (ClientSocial.isSharing() || server != null) {
                int bw = ui.buttonWidth(tr("social.invite"), true);
                if (ui.button(edge - bw, y + 3, bw, 16, tr("social.invite"), Ui.HOST, Ui.ACCENT, true)) {
                    s.invite(f, server);
                    status(tr("social.invited", f.displayName()), true);
                }
                edge -= bw + 4;
            }
        }
        ui.text(ui.trim(f.displayName(), edge - left - 24), left + 23, y + 7, Ui.TEXT);

        int cx = left + width / 2, top = y + BAR + 1;
        if (f.relation != Relation.FRIEND) {
            int cy = y + h / 2 - 20;
            ui.centered(statusOf(f), cx, cy, Ui.TEXT);
            ui.centered(matsukari.kizuna.net.Crypto.pretty(f.id), cx, cy + 14, Ui.DIM);
            if (f.relation == Relation.INCOMING) {
                if (ui.button(cx - 84, cy + 32, 80, 18, tr("social.accept"), Ui.CHECK, Ui.GREEN, true)) s.accept(f);
                if (ui.button(cx + 4, cy + 32, 80, 18, tr("social.refuse"), Ui.CLOSE, 0, true)) s.remove(f, false);
            } else if (f.relation == Relation.OUTGOING) {
                ui.centered(tr("social.waiting2"), cx, cy + 28, Ui.DIM);
            }
            return;
        }
        s.markRead(f);
        List<Friend.Message> messages = f.chat;
        int max = width * 2 / 3, content = 6;
        for (Friend.Message m : messages) content += ui.font.listFormattedStringToWidth(m.text, max).size() * 10 + 20;
        if (!shown.equals(f.id)) {
            shown = f.id;
            chat.toEnd();
        }
        int bottom = y + h - 26, cy = ui.beginScroll(chat, left, top, width, bottom - top, content) + 6;
        if (content < bottom - top) cy += bottom - top - content;
        for (Friend.Message m : messages) {
            List<String> lines = ui.font.listFormattedStringToWidth(m.text, max);
            int mh = lines.size() * 10 + 6;
            if (ui.visible(cy, mh + 14)) {
                int mw = 0;
                for (String l : lines) mw = Math.max(mw, ui.font.getStringWidth(l));
                mw += 10;
                int mx = m.mine ? left + width - 10 - mw : left + 8;
                String time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale()).format(new Date(m.time));
                boolean hot = ui.hover(left, cy, width, mh + 4);
                ui.rect(mx, cy, mw, mh, m.mine ? 0xFF2B4E8C : Ui.ITEM);
                ui.rect(mx, cy + mh - 1, mw, 1, m.mine ? Ui.ACCENT : Ui.HOVER);
                for (int i = 0; i < lines.size(); i++) ui.text(lines.get(i), mx + 5, cy + 4 + i * 10, Ui.TEXT);
                if (hot) ui.text(time, m.mine ? mx + mw - ui.font.getStringWidth(time) : mx, cy + mh + 2, 0xFF70707A);
            }
            cy += mh + 14;
        }
        ui.endScroll();
        if (messages.isEmpty()) ui.centered(tr("social.no_messages"), cx, y + h / 2, Ui.DIM);
        ui.field(message, left + 5, y + h - 22, width - 28, 18);
        if (ui.button(right - 18, y + h - 22, 18, 18, null, Ui.SEND, Ui.ACCENT, !message.text().trim().isEmpty())) enter(message);
    }

    @Override
    protected void enter(Ui.Field field) {
        Social s = ClientSocial.get();
        if (field == code) {
            String error = s.add(code.text());
            if (error != null) {
                status(tr("social.error." + error), false);
                return;
            }
            selected = matsukari.kizuna.net.Crypto.parseId(code.text());
            adding = false;
            status(tr("social.sent"), true);
            return;
        }
        Friend f = selected == null ? null : s.get(selected);
        if (f == null || message.text().trim().isEmpty()) return;
        s.chat(f, message.text());
        if (!f.online) status(tr("social.offline_message"), false);
        message.set("");
        chat.toEnd();
    }

    @Override
    protected boolean hasDialog() { return adding || removing; }

    @Override
    protected void dialog() {
        Social s = ClientSocial.get();
        if (adding) {
            int[] at = dialogBox(230, 104, tr("social.add"));
            ui.text(tr("social.add_hint"), at[0], at[1], Ui.DIM);
            ui.text(tr("social.add_hint2"), at[0], at[1] + 11, Ui.DIM);
            ui.field(code, at[0], at[1] + 27, 210, 18);
            if (ui.button(at[0] + 108, at[1] + 53, 102, 18, tr("social.send"), Ui.SEND, Ui.ACCENT, !code.text().trim().isEmpty())) enter(code);
            if (ui.button(at[0], at[1] + 53, 102, 18, tr("cancel"))) adding = false;
            return;
        }
        Friend f = selected == null ? null : s.get(selected);
        if (f == null) {
            removing = false;
            return;
        }
        int[] at = dialogBox(260, 74, tr("social.remove_title", f.displayName()));
        ui.text(tr("social.remove_hint"), at[0], at[1], Ui.DIM);
        if (ui.button(at[0], at[1] + 22, 76, 18, tr("cancel"))) removing = false;
        if (ui.button(at[0] + 82, at[1] + 22, 76, 18, tr("social.block"), Ui.BLOCK, 0, f.relation != Relation.BLOCKED)) {
            s.remove(f, true);
            removing = false;
        }
        if (ui.button(at[0] + 164, at[1] + 22, 76, 18, tr("social.remove"), Ui.TRASH, Ui.RED, true)) {
            s.remove(f, false);
            removing = false;
        }
    }

    @Override
    protected boolean key(char c, int key) {
        if (key == org.lwjgl.input.Keyboard.KEY_ESCAPE && hasDialog()) {
            adding = removing = false;
            return true;
        }
        return false;
    }
}
