package matsukari.kizuna.client.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import matsukari.kizuna.client.ClientSocial;
import matsukari.kizuna.net.Friend;
import matsukari.kizuna.net.Threads;
import matsukari.kizuna.net.Tunnel;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.world.GameType;
import net.minecraft.world.storage.WorldSummary;

/** Choose a world, the rules and who may come in; or see who is inside. */
public final class HostScreen extends KScreen {
    private static final GameType[] MODES = {GameType.SURVIVAL, GameType.CREATIVE, GameType.ADVENTURE};

    private final Ui.Scroll worldScroll = new Ui.Scroll(), friendScroll = new Ui.Scroll();
    private final Set<String> invited = new HashSet<>();
    private List<WorldSummary> worlds = Collections.emptyList();
    private WorldSummary world;
    private GameType mode = GameType.SURVIVAL;
    private boolean cheats, open = true;

    public HostScreen(GuiScreen parent) { super(parent, tr("host.title")); }

    private boolean inWorld() { return mc.world != null && mc.isIntegratedServerRunning(); }

    @Override
    public void initGui() {
        super.initGui();
        if (inWorld()) {
            mode = mc.playerController.getCurrentGameType();
            cheats = mc.getIntegratedServer().worlds[0].getWorldInfo().areCommandsAllowed();
            open = !ClientSocial.isSharing() || ClientSocial.isOpenToFriends();
            return;
        }
        try {
            worlds = new ArrayList<>(mc.getSaveLoader().getSaveList());
            Collections.sort(worlds);
            if (world == null && !worlds.isEmpty()) choose(worlds.get(0));
        } catch (net.minecraft.client.AnvilConverterException e) {
            Threads.LOG.error("The worlds could not be listed", e);
        }
    }

    private void choose(WorldSummary s) {
        world = s;
        mode = s.getEnumGameType() == GameType.SPECTATOR ? GameType.SURVIVAL : s.getEnumGameType();
        cheats = s.getCheatsEnabled();
    }

    @Override
    protected void content() {
        if (ClientSocial.get() == null) {
            ui.centered(tr("social.broken"), x + w / 2, y + h / 2, Ui.DIM);
            return;
        }
        int half = w / 2, top = y + BAR + 1;
        ui.rect(x + half, top, 1, h - BAR - 1, Ui.LINE);
        boolean sharing = ClientSocial.isSharing();
        if (sharing) guests(x, top, half);
        else if (inWorld()) current(x, top, half);
        else worldList(x, top, half);
        rules(x + half + 1, top, w - half - 1, sharing);
    }

    private void worldList(int left, int top, int width) {
        int bottom = y + h, cy = ui.beginScroll(worldScroll, left, top, width, bottom - top, worlds.size() * 30 + 4) + 2;
        for (WorldSummary s : worlds) {
            boolean on = s == world;
            if (on || ui.hover(left, cy, width, 30)) ui.rect(left, cy, width, 30, on ? Ui.ITEM : 0xFF1E1E23);
            if (on) ui.rect(left, cy, 2, 30, Ui.ACCENT);
            String name = s.getDisplayName().isEmpty() ? s.getFileName() : s.getDisplayName();
            ui.text(ui.trim(name, width - 20), left + 9, cy + 6, Ui.TEXT);
            String when = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, locale()).format(new java.util.Date(s.getLastTimePlayed()));
            ui.text(ui.trim(I18n.format("gameMode." + s.getEnumGameType().getName()) + ", " + when, width - 20), left + 9, cy + 17, Ui.DIM);
            if (ui.clicked(left, cy, width, 30)) choose(s);
            cy += 30;
        }
        ui.endScroll();
        if (worlds.isEmpty()) ui.centered(tr("host.no_worlds"), left + width / 2, top + 40, Ui.DIM);
    }

    private void current(int left, int top, int width) {
        ui.icon(Ui.HOST, left + width / 2 - 6, y + h / 2 - 30, Ui.ACCENT);
        ui.centered(ui.trim(mc.getIntegratedServer().getWorldName(), width - 20), left + width / 2, y + h / 2 - 10, Ui.TEXT);
        int cy = y + h / 2 + 6;
        for (String l : ui.font.listFormattedStringToWidth(tr("host.current"), width - 30)) {
            ui.centered(l, left + width / 2, cy, Ui.DIM);
            cy += 10;
        }
    }

    private void guests(int left, int top, int width) {
        ui.text(tr("host.inside"), left + 9, top + 8, Ui.DIM);
        int cy = top + 22;
        Map<String, Tunnel> guests = ClientSocial.get().guests();
        for (Map.Entry<String, Tunnel> e : guests.entrySet()) {
            Friend f = ClientSocial.get().get(e.getKey());
            if (f == null) continue;
            ui.rect(left + 6, cy, width - 12, 24, Ui.ITEM);
            ui.face(SocialScreen.lookOf(f), left + 10, cy + 4, 16);
            ui.text(ui.trim(f.displayName(), width - 80), left + 31, cy + 3, Ui.TEXT);
            ui.text(e.getValue().ping() + " ms" + (e.getValue().isRelayed() ? ", relay" : ""), left + 31, cy + 13, Ui.DIM);
            if (ui.iconButton(left + width - 26, cy + 4, Ui.CLOSE, tr("host.kick"))) {
                f.invited = false;
                e.getValue().close();
            }
            cy += 27;
        }
        if (guests.isEmpty()) ui.text(tr("host.nobody"), left + 9, cy + 2, Ui.TEXT);
        if (ui.button(left + 6, y + h - 24, width - 12, 18, tr("host.stop"), Ui.CLOSE, Ui.RED, true)) ClientSocial.stopSharing();
    }

    private void rules(int left, int top, int width, boolean sharing) {
        int cy = top + 7, right = left + width - 8;
        if (!sharing) {
            ui.text(tr("host.mode"), left + 8, cy + 3, Ui.TEXT);
            String name = I18n.format("gameMode." + mode.getName());
            int bw = Math.max(80, ui.buttonWidth(name, false));
            if (ui.button(right - bw, cy, bw, 15, name)) mode = MODES[(java.util.Arrays.asList(MODES).indexOf(mode) + 1) % MODES.length];
            cy += 20;
            ui.text(tr("host.cheats"), left + 8, cy + 2, Ui.TEXT);
            if (ui.toggle(right - 22, cy, cheats)) cheats = !cheats;
            cy += 18;
        }
        ui.text(tr("host.open"), left + 8, cy + 2, Ui.TEXT);
        if (ui.toggle(right - 22, cy, open)) {
            open = !open;
            if (sharing) ClientSocial.setOpenToFriends(open);
        }
        cy += 16;
        ui.rect(left + 8, cy, width - 16, 1, Ui.LINE);
        ui.text(tr("host.invite"), left + 8, cy + 6, Ui.DIM);
        cy += 18;
        List<Friend> friends = ClientSocial.friends();
        if (sharing) friends.removeIf(f -> ClientSocial.get().guests().containsKey(f.id));
        int bottom = sharing ? y + h - 4 : y + h - 30;
        int fy = ui.beginScroll(friendScroll, left, cy, width, bottom - cy, friends.size() * 22);
        for (Friend f : friends) {
            if (ui.hover(left, fy, width, 22)) ui.rect(left, fy, width, 22, 0xFF1E1E23);
            ui.face(SocialScreen.lookOf(f), left + 9, fy + 5, 12);
            ui.text(ui.trim(f.displayName(), width - 100), left + 27, fy + 7, f.online ? Ui.TEXT : Ui.DIM);
            if (!f.online) {
                String off = tr("social.offline");
                ui.text(off, right - ui.font.getStringWidth(off) - 4, fy + 7, 0xFF66666F);
            } else if (sharing) {
                String label = tr(f.invited ? "host.invited" : "social.invite");
                int bw = ui.buttonWidth(label, false);
                if (ui.button(right - bw - 2, fy + 3, bw, 15, label, -1, f.invited ? 0 : Ui.ACCENT, true)) ClientSocial.get().invite(f, null);
            } else {
                boolean on = invited.contains(f.id);
                ui.box(right - 15, fy + 5, 12, 12, on ? Ui.ACCENT : 0xFF101013, on ? Ui.ACCENT : Ui.EDGE);
                if (on) ui.icon(Ui.CHECK, right - 15, fy + 5, 0xFFFFFFFF);
                if (ui.clicked(left, fy, width, 22) && !invited.remove(f.id)) invited.add(f.id);
            }
            fy += 22;
        }
        ui.endScroll();
        if (ClientSocial.friends().isEmpty()) ui.centered(tr("host.no_friends"), left + width / 2, cy + 16, Ui.DIM);
        if (sharing) return;
        if (ui.button(left + 8, y + h - 24, width - 16, 18, tr("host.start"), Ui.HOST, Ui.ACCENT, inWorld() || world != null)) {
            List<Friend> list = new ArrayList<>();
            for (Friend f : friends) if (invited.contains(f.id)) list.add(f);
            if (inWorld()) ClientSocial.share(mode, cheats, open, list);
            else ClientSocial.host(world, mode, cheats, open, list);
        }
    }
}
