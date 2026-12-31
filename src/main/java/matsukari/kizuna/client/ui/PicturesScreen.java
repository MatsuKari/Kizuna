package matsukari.kizuna.client.ui;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import matsukari.kizuna.client.Shots;
import matsukari.kizuna.client.Shots.Picture;
import matsukari.kizuna.client.Shots.Shot;
import net.minecraft.client.gui.GuiScreen;

/** The screenshots, by day, and one of them in full. */
public final class PicturesScreen extends KScreen {
    /** A line of the page: a date, or a row of pictures. */
    private static final class Row {
        String day;
        final List<Shot> shots = new ArrayList<>();
    }

    private static int columns = 4;

    private final Ui.Scroll scroll = new Ui.Scroll();
    private List<Shot> all = new ArrayList<>(), shown = new ArrayList<>();
    private List<Row> rows = new ArrayList<>();
    private boolean favorites;
    private Shot open, deleting;
    private Picture picture;
    private float zoom = 1, panX, panY;
    private int dragX = -1, dragY;

    public PicturesScreen(GuiScreen parent) { super(parent, tr("pictures.title")); }

    @Override
    protected int maxWidth() { return 600; }

    @Override
    protected int maxHeight() { return 340; }

    @Override
    public void initGui() {
        super.initGui();
        all = Shots.list();
        arrange();
    }

    @Override
    public void onGuiClosed() {
        super.onGuiClosed();
        Shots.drop(picture);
        picture = null;
        open = null;
        Shots.dropAll();
    }

    private void arrange() {
        shown = new ArrayList<>();
        for (Shot s : all) if (!favorites || s.favorite) shown.add(s);
        rows = new ArrayList<>();
        DateFormat f = DateFormat.getDateInstance(DateFormat.LONG, locale());
        String today = f.format(new Date()), yesterday = f.format(new Date(System.currentTimeMillis() - 86_400_000L)), last = null;
        Row row = null;
        for (Shot s : shown) {
            String day = f.format(new Date(s.time));
            if (!day.equals(last)) {
                last = day;
                Row d = new Row();
                d.day = day.equals(today) ? tr("pictures.today") : day.equals(yesterday) ? tr("pictures.yesterday") : day;
                rows.add(d);
                row = null;
            }
            if (row == null || row.shots.size() == columns) rows.add(row = new Row());
            row.shots.add(s);
        }
    }

    @Override
    protected void content() {
        if (open != null) viewer();
        else grid();
    }

    private void grid() {
        int right = x + w - 3;
        if (ui.iconButton(right - 16, y + 3, Ui.RELOAD, tr("reload"))) {
            Shots.dropAll();
            all = Shots.list();
            arrange();
        }
        if (ui.iconButton(right - 35, y + 3, Ui.FOLDER, tr("folder"))) openFolder(Shots.folder());
        if (ui.iconButton(right - 54, y + 3, Ui.PLUS, tr("pictures.bigger")) && columns > 2) {
            columns--;
            arrange();
        }
        if (ui.button(right - 73, y + 3, 16, 16, "-") && columns < 6) {
            columns++;
            arrange();
        }
        int tabs = x + w / 2 - 30;
        if (ui.tab(tabs, y + 7, tr("pictures.all"), !favorites) || ui.tab(tabs + ui.font.getStringWidth(tr("pictures.all")) + 14, y + 7, tr("pictures.favorites"), favorites)) {
            favorites = !favorites;
            scroll.toTop();
            arrange();
        }
        int top = y + BAR + 1, cell = (w - 18) / columns, high = cell * 9 / 16, content = 6;
        for (Row r : rows) content += r.day != null ? 16 : high;
        int cy = ui.beginScroll(scroll, x, top, w, y + h - top, content) + 4;
        Shot clicked = null;
        boolean changed = false;
        for (Row r : rows) {
            int rh = r.day != null ? 16 : high;
            if (ui.visible(cy, rh)) {
                if (r.day != null) {
                    ui.centered(r.day, x + w / 2, cy + 4, Ui.DIM);
                } else {
                    for (int i = 0; i < r.shots.size(); i++) {
                        Shot s = r.shots.get(i);
                        int cx = x + 6 + i * cell, cw = cell - 4, ch = high - 4;
                        boolean hot = ui.hover(cx, cy, cw, ch);
                        ui.rect(cx, cy, cw, ch, 0xFF101013);
                        Picture p = Shots.thumb(s.file);
                        if (p.texture != null) cover(p, cx, cy, cw, ch);
                        else ui.icon(p.failed ? Ui.WARNING : Ui.IMAGE, cx + cw / 2 - 6, cy + ch / 2 - 6, 0xFF4B4B55);
                        if (hot) ui.outline(cx, cy, cw, ch, Ui.ACCENT);
                        if (hot || s.favorite) {
                            ui.icon(s.favorite ? Ui.STAR : Ui.STAR_EMPTY, cx + cw - 15, cy + 3, s.favorite ? Ui.GOLD : 0xFFFFFFFF);
                            if (ui.clicked(cx + cw - 17, cy + 1, 16, 16)) {
                                s.favorite = !s.favorite;
                                changed = true;
                            }
                        }
                        if (ui.clicked(cx, cy, cw, ch)) clicked = s;
                    }
                }
            }
            cy += rh;
        }
        ui.endScroll();
        if (shown.isEmpty()) {
            ui.icon(Ui.IMAGE, x + w / 2 - 6, y + h / 2 - 16, Ui.DIM);
            ui.centered(tr(favorites ? "pictures.no_favorites" : "pictures.empty"), x + w / 2, y + h / 2 + 2, Ui.DIM);
        }
        if (changed) {
            Shots.saveFavorites(all);
            arrange();
        }
        if (clicked != null) show(clicked);
    }

    /** Fills the cell, cutting what is left over. */
    private void cover(Picture p, int cx, int cy, int cw, int ch) {
        float u = 0, v = 0, uw = 1, vh = 1, a = (float) p.width / p.height, b = (float) cw / ch;
        if (a > b) {
            uw = b / a;
            u = (1 - uw) / 2;
        } else {
            vh = a / b;
            v = (1 - vh) / 2;
        }
        quad(p, cx, cy, cw, ch, u, v, u + uw, v + vh);
    }

    private void quad(Picture p, double qx, double qy, double qw, double qh, double u0, double v0, double u1, double v1) {
        mc.getTextureManager().bindTexture(p.texture);
        net.minecraft.client.renderer.GlStateManager.color(1, 1, 1, 1);
        org.lwjgl.opengl.GL11.glTexParameteri(3553, 10241, 9729);
        org.lwjgl.opengl.GL11.glTexParameteri(3553, 10240, zoom >= 3 ? 9728 : 9729);
        net.minecraft.client.renderer.BufferBuilder b = net.minecraft.client.renderer.Tessellator.getInstance().getBuffer();
        b.begin(7, net.minecraft.client.renderer.vertex.DefaultVertexFormats.POSITION_TEX);
        b.pos(qx, qy + qh, 0).tex(u0, v1).endVertex();
        b.pos(qx + qw, qy + qh, 0).tex(u1, v1).endVertex();
        b.pos(qx + qw, qy, 0).tex(u1, v0).endVertex();
        b.pos(qx, qy, 0).tex(u0, v0).endVertex();
        net.minecraft.client.renderer.Tessellator.getInstance().draw();
    }

    // ---- one picture ----

    private void show(Shot s) {
        Shots.drop(picture);
        open = s;
        zoom = 1;
        panX = panY = 0;
        picture = Shots.load(s.file, Math.min(4096, net.minecraft.client.Minecraft.getGLMaximumTextureSize()));
    }

    private void step(int d) {
        int i = shown.indexOf(open) + d;
        if (i >= 0 && i < shown.size()) show(shown.get(i));
    }

    private void close() {
        Shots.drop(picture);
        picture = null;
        open = null;
        zoom = 1;
    }

    private void viewer() {
        int right = x + w - 3;
        if (ui.iconButton(right - 16, y + 3, Ui.CLOSE, tr("close"))) {
            close();
            return;
        }
        if (ui.iconButton(right - 35, y + 3, Ui.TRASH, tr("delete"))) deleting = open;
        if (ui.iconButton(right - 54, y + 3, Ui.COPY, tr("pictures.copy"))) {
            Shots.copy(open, ok -> status(tr(ok ? "pictures.copied" : "pictures.copy_failed"), ok));
        }
        if (ui.iconButton(right - 73, y + 3, open.favorite ? Ui.STAR : Ui.STAR_EMPTY, tr("pictures.favorite"))) {
            open.favorite = !open.favorite;
            Shots.saveFavorites(all);
        }
        int left = x + 1, top = y + BAR + 1, vw = w - 2, vh = h - BAR - 16;
        ui.rect(left, top, vw, vh, 0xFF0B0B0D);
        if (picture.texture == null) {
            ui.centered(tr(picture.failed ? "pictures.broken" : "pictures.loading"), x + w / 2, y + h / 2, Ui.DIM);
        } else {
            float fit = Math.min((float) vw / picture.width, (float) vh / picture.height);
            if (ui.wheel != 0 && ui.hover(left, top, vw, vh)) {
                float before = zoom;
                zoom = Math.max(1, Math.min(12, zoom * (ui.wheel > 0 ? 1.25F : 0.8F)));
                // the point under the cursor stays where it is
                float ox = ui.mx - (left + vw / 2F), oy = ui.my - (top + vh / 2F);
                panX = ox - (ox - panX) * zoom / before;
                panY = oy - (oy - panY) * zoom / before;
                ui.wheel = 0;
            }
            if (Mouse.isButtonDown(0) && zoom > 1 && (dragX >= 0 || ui.hover(left + 24, top, vw - 48, vh))) {
                if (dragX >= 0) {
                    panX += ui.mx - dragX;
                    panY += ui.my - dragY;
                }
                dragX = ui.mx;
                dragY = ui.my;
            } else {
                dragX = -1;
            }
            float pw = picture.width * fit * zoom, ph = picture.height * fit * zoom;
            float mx = Math.max(0, (pw - vw) / 2), my = Math.max(0, (ph - vh) / 2);
            panX = Math.max(-mx, Math.min(mx, panX));
            panY = Math.max(-my, Math.min(my, panY));
            ui.beginScroll(new Ui.Scroll(), left, top, vw, vh, 0);
            quad(picture, left + (vw - pw) / 2 + panX, top + (vh - ph) / 2 + panY, pw, ph, 0, 0, 1, 1);
            ui.endScroll();
        }
        int i = shown.indexOf(open);
        if (i > 0 && ui.button(left + 4, top + vh / 2 - 12, 16, 24, null, Ui.LEFT, 0, true)) step(-1);
        else if (i >= 0 && i < shown.size() - 1 && ui.button(left + vw - 20, top + vh / 2 - 12, 16, 24, null, Ui.RIGHT, 0, true)) step(1);
        String info = open.file.getName() + "   " + (picture.fullWidth > 0 ? picture.fullWidth + "x" + picture.fullHeight + "   " : "") + open.file.length() / 1024 + " KB";
        ui.text(ui.trim(info, w - 70), x + 6, y + h - 11, Ui.DIM);
        String count = (i + 1) + "/" + shown.size();
        ui.text(count, right - ui.font.getStringWidth(count) - 3, y + h - 11, Ui.DIM);
    }

    @Override
    protected void back() {
        if (open != null) close();
        else super.back();
    }

    @Override
    protected boolean hasDialog() { return deleting != null; }

    @Override
    protected void dialog() {
        int[] at = dialogBox(240, 70, tr("delete.title", deleting.file.getName()));
        ui.text(tr("pictures.delete_hint"), at[0], at[1], Ui.DIM);
        if (ui.button(at[0], at[1] + 18, 107, 18, tr("cancel"))) {
            deleting = null;
        } else if (ui.button(at[0] + 113, at[1] + 18, 107, 18, tr("delete"), Ui.TRASH, Ui.RED, true)) {
            Shot gone = deleting;
            deleting = null;
            int i = shown.indexOf(gone);
            if (!Shots.delete(gone)) {
                status(tr("pictures.delete_failed"), false);
                return;
            }
            all.remove(gone);
            arrange();
            if (shown.isEmpty()) close();
            else show(shown.get(Math.min(Math.max(i, 0), shown.size() - 1)));
        }
    }

    @Override
    protected boolean key(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE && deleting != null) {
            deleting = null;
            return true;
        }
        if (open == null) return false;
        if (key == Keyboard.KEY_LEFT) step(-1);
        else if (key == Keyboard.KEY_RIGHT) step(1);
        else if (key == Keyboard.KEY_DELETE) deleting = open;
        else return false;
        return true;
    }
}
