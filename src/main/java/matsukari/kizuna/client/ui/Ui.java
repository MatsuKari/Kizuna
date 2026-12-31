package matsukari.kizuna.client.ui;

import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import matsukari.kizuna.client.Looks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

/**
 * The look of every Kizuna screen, and its controls. Controls are drawn and asked about in one call
 * ({@code if (ui.button(...)) doIt();}), and clicks are answered in the frame after they happen.
 * Sizes are in units of an own scale, so the screens fit whatever the GUI scale of the game is.
 */
public final class Ui {
    public static final int PANEL = 0xFF17171A, BAR = 0xFF212126, ITEM = 0xFF2A2A30, HOVER = 0xFF383840, EDGE = 0xFF34343C, LINE = 0xFF2C2C33,
        TEXT = 0xFFE9E9EC, DIM = 0xFF9595A0, ACCENT = 0xFF3B7BEA, ACCENT_HOVER = 0xFF5591F5, GREEN = 0xFF35B15B, RED = 0xFFD6424D, GOLD = 0xFFF2B93B;

    public static final int LOGO = 0, FRIENDS = 1, HOST = 2, SHIRT = 3, IMAGE = 4, SETTINGS = 5, SMILE = 6, PLUS = 7, CLOSE = 8, CHECK = 9, STAR = 10, STAR_EMPTY = 11,
        TRASH = 12, FOLDER = 13, COPY = 14, CHAT = 15, SEND = 16, LEFT = 17, RIGHT = 18, RELOAD = 19, CAPE = 20, JOIN = 21, BLOCK = 22, WARNING = 23;

    private static final ResourceLocation ICONS = new ResourceLocation("kizuna", "textures/icons.png");

    public final Minecraft mc = Minecraft.getMinecraft();
    public final FontRenderer font = mc.fontRenderer;
    /** Size of the window in units of this scale. */
    public int width, height;
    public int mx, my;
    /** A click nobody has used yet: -1 none, 0 left, 1 right. */
    int click = -1;
    int wheel;
    private float scale;
    private int factor;
    private boolean blocked;
    private int clipX, clipY, clipR = Integer.MAX_VALUE, clipB = Integer.MAX_VALUE;
    private String tooltip;

    /** Starts drawing. Every call needs its {@link #end}. */
    void begin(int click, int wheel) {
        ScaledResolution r = new ScaledResolution(mc);
        factor = Math.max(1, Math.min(mc.displayWidth / 500, mc.displayHeight / 300));
        scale = (float) factor / r.getScaleFactor();
        width = (mc.displayWidth + factor - 1) / factor;
        height = (mc.displayHeight + factor - 1) / factor;
        mx = Mouse.getX() / factor;
        my = height - 1 - Mouse.getY() / factor;
        this.click = click;
        this.wheel = wheel;
        tooltip = null;
        blocked = false;
        GlStateManager.pushMatrix();
        GlStateManager.scale(scale, scale, 1);
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1, 1, 1, 1);
    }

    public void end() {
        if (tooltip != null) {
            GlStateManager.translate(0, 0, 400);
            int w = font.getStringWidth(tooltip), x = Math.max(2, Math.min(mx + 8, width - w - 8)), y = my > 24 ? my - 16 : my + 12;
            box(x, y, w + 8, 14, 0xFF0F0F12, EDGE);
            text(tooltip, x + 4, y + 3, TEXT);
        }
        GlStateManager.enableDepth();
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
    }

    /** For things drawn over the game or over a screen that is not ours. Nothing in it can be clicked. */
    public static Ui overlay() {
        Ui u = new Ui();
        u.begin(-1, 0);
        GlStateManager.translate(0, 0, 500);
        return u;
    }

    /** While true controls are only drawn: something is open on top of them. */
    public void block(boolean b) { blocked = b; }

    // ---- shapes ----

    public void rect(int x, int y, int w, int h, int color) {
        Gui.drawRect(x, y, x + w, y + h, color);
        GlStateManager.enableBlend();
    }

    public void box(int x, int y, int w, int h, int color, int edge) {
        rect(x, y, w, h, edge);
        rect(x + 1, y + 1, w - 2, h - 2, color);
    }

    public void outline(int x, int y, int w, int h, int color) {
        rect(x, y, w, 1, color);
        rect(x, y + h - 1, w, 1, color);
        rect(x, y + 1, 1, h - 2, color);
        rect(x + w - 1, y + 1, 1, h - 2, color);
    }

    public void text(String s, int x, int y, int color) { font.drawStringWithShadow(s, x, y, color); }

    public void centered(String s, int x, int y, int color) { text(s, x - font.getStringWidth(s) / 2, y, color); }

    public String trim(String s, int w) {
        return font.getStringWidth(s) <= w ? s : font.trimStringToWidth(s, Math.max(0, w - 6)).trim() + "...";
    }

    public void icon(int i, int x, int y, int color) {
        mc.getTextureManager().bindTexture(ICONS);
        GlStateManager.color((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, (color >>> 24) / 255F);
        Gui.drawModalRectWithCustomSizedTexture(x, y, i % 8 * 16, i / 8 * 16, 12, 12, 128, 64);
        GlStateManager.color(1, 1, 1, 1);
    }

    /** The whole texture, stretched. */
    public void image(ResourceLocation r, int x, int y, int w, int h) {
        mc.getTextureManager().bindTexture(r);
        GlStateManager.color(1, 1, 1, 1);
        Gui.drawScaledCustomSizeModalRect(x, y, 0, 0, 1, 1, w, h, 1, 1);
    }

    /** Front of the head, hat included. */
    public void face(Looks.Look l, int x, int y, int size) {
        mc.getTextureManager().bindTexture(l.skin);
        GlStateManager.color(1, 1, 1, 1);
        Gui.drawScaledCustomSizeModalRect(x, y, 8, 8, 8, 8, size, size, 64, 64);
        GlStateManager.enableBlend();
        Gui.drawScaledCustomSizeModalRect(x, y, 40, 8, 8, 8, size, size, 64, 64);
    }

    // ---- input ----

    public boolean hover(int x, int y, int w, int h) {
        return !blocked && mx >= Math.max(x, clipX) && my >= Math.max(y, clipY) && mx < Math.min(x + w, clipR) && my < Math.min(y + h, clipB);
    }

    public boolean clicked(int x, int y, int w, int h) { return clicked(x, y, w, h, 0); }

    public boolean clicked(int x, int y, int w, int h, int button) {
        if (click != button || !hover(x, y, w, h)) return false;
        click = -1;
        return true;
    }

    public void tooltip(String s) { tooltip = s; }

    private boolean press(int x, int y, int w, int h) {
        if (!clicked(x, y, w, h)) return false;
        mc.getSoundHandler().playSound(net.minecraft.client.audio.PositionedSoundRecord.getMasterRecord(net.minecraft.init.SoundEvents.UI_BUTTON_CLICK, 1));
        return true;
    }

    public boolean button(int x, int y, int w, int h, String label, int icon, int color, boolean enabled) {
        boolean hot = enabled && hover(x, y, w, h);
        int fill = !enabled ? BAR : color == ACCENT ? (hot ? ACCENT_HOVER : ACCENT) : color == 0 ? (hot ? HOVER : ITEM) : (hot ? lighter(color) : color);
        rect(x, y, w, h, fill);
        rect(x, y, w, 1, lighter(fill));
        rect(x, y + h - 1, w, 1, darker(fill));
        int c = enabled ? TEXT : 0xFF66666F, tw = label == null ? 0 : font.getStringWidth(label);
        if (label == null) {
            icon(icon, x + (w - 12) / 2, y + (h - 12) / 2, c);
        } else {
            int all = tw + (icon >= 0 ? 15 : 0), at = x + (w - all) / 2;
            if (icon >= 0) icon(icon, at, y + (h - 12) / 2, c);
            text(label, at + all - tw, y + (h - 8) / 2, c);
        }
        return enabled && press(x, y, w, h);
    }

    public boolean button(int x, int y, int w, int h, String label) { return button(x, y, w, h, label, -1, 0, true); }

    /** A square button with a picture and a tooltip. */
    public boolean iconButton(int x, int y, int icon, String hint) {
        if (hover(x, y, 16, 16)) tooltip(hint);
        return button(x, y, 16, 16, null, icon, 0, true);
    }

    public int buttonWidth(String label, boolean icon) { return font.getStringWidth(label) + (icon ? 27 : 14); }

    /** @return true when it was clicked; the caller changes the value */
    public boolean toggle(int x, int y, boolean on) {
        rect(x, y, 22, 11, on ? ACCENT : HOVER);
        rect(on ? x + 12 : x + 1, y + 1, 9, 9, 0xFFFFFFFF);
        return press(x, y, 22, 11);
    }

    /** One word of a row where only one can be on. */
    public boolean tab(int x, int y, String label, boolean on) {
        int w = font.getStringWidth(label);
        boolean hot = hover(x - 3, y - 3, w + 6, 14);
        text(label, x, y, on ? ACCENT_HOVER : hot ? TEXT : DIM);
        return press(x - 3, y - 3, w + 6, 14);
    }

    static int lighter(int c) { return shade(c, 22); }

    static int darker(int c) { return shade(c, -16); }

    private static int shade(int c, int d) {
        int r = Math.max(0, Math.min(255, (c >> 16 & 255) + d)), g = Math.max(0, Math.min(255, (c >> 8 & 255) + d)), b = Math.max(0, Math.min(255, (c & 255) + d));
        return c & 0xFF000000 | r << 16 | g << 8 | b;
    }

    // ---- text fields ----

    public static final class Field {
        final GuiTextField box;
        private final String hint;

        public Field(String hint, int max) {
            this.hint = hint;
            box = new GuiTextField(0, Minecraft.getMinecraft().fontRenderer, 0, 0, 100, 10);
            box.setMaxStringLength(max);
            box.setEnableBackgroundDrawing(false);
        }

        public String text() { return box.getText(); }

        public void set(String s) { box.setText(s); }

        public void focus() { box.setFocused(true); }

        public boolean focused() { return box.isFocused(); }

        boolean key(char c, int key) { return box.isFocused() && box.textboxKeyTyped(c, key); }
    }

    public void field(Field f, int x, int y, int w, int h) {
        box(x, y, w, h, 0xFF101013, f.focused() ? ACCENT : EDGE);
        f.box.x = x + 5;
        f.box.y = y + (h - 8) / 2;
        f.box.width = w - 10;
        if (click == 0 && !blocked) {
            boolean in = hover(x, y, w, h);
            f.box.setFocused(in);
            if (in) {
                f.box.mouseClicked(Math.max(mx, f.box.x), f.box.y + 1, 0);
                click = -1;
            }
        }
        if (f.text().isEmpty() && !f.focused()) text(trim(f.hint, w - 10), x + 5, y + (h - 8) / 2, 0xFF6C6C76);
        else f.box.drawTextBox();
        GlStateManager.enableBlend();
    }

    // ---- scrolling ----

    public static final class Scroll {
        private float at, target;
        private boolean dragging;
        private int max;
        /** Follows the end, for chats. */
        public boolean stick;

        public void toEnd() { target = at = max = 1 << 20; }

        public void toTop() { target = at = 0; }
    }

    /**
     * Everything until {@link #endScroll} is cut to this area.
     *
     * @return where the content starts: draw it at this height
     */
    public int beginScroll(Scroll s, int x, int y, int w, int h, int content) {
        int max = Math.max(0, content - h);
        boolean atEnd = s.stick && s.target >= s.max - 2;
        s.max = max;
        if (atEnd) s.target = s.at = max;
        if (wheel != 0 && hover(x, y, w, h)) {
            s.target -= Integer.signum(wheel) * 36;
            wheel = 0;
        }
        if (max > 0) {
            int bar = Math.max(16, h * h / content), track = h - bar;
            if (clicked(x + w - 5, y, 6, h)) s.dragging = true;
            if (!Mouse.isButtonDown(0)) s.dragging = false;
            if (s.dragging) s.target = s.at = (float) (my - y - bar / 2) / track * max;
            s.target = Math.max(0, Math.min(max, s.target));
            s.at = Math.max(0, Math.min(max, s.at + (s.target - s.at) * 0.35F));
            if (Math.abs(s.at - s.target) < 0.5F) s.at = s.target;
            rect(x + w - 3, y + Math.round(s.at / max * track), 2, bar, s.dragging ? DIM : 0xFF4B4B55);
        } else {
            s.at = s.target = 0;
        }
        clipX = x;
        clipY = y;
        clipR = x + w - (max > 0 ? 5 : 0);
        clipB = y + h;
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        // the first row of units may be cut by the edge of the window, so count from the bottom
        GL11.glScissor(x * factor, Math.max(0, mc.displayHeight - (y + h) * factor), w * factor, h * factor);
        return y - Math.round(s.at);
    }

    public void endScroll() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        clipX = clipY = 0;
        clipR = clipB = Integer.MAX_VALUE;
    }

    public boolean visible(int y, int h) { return y < clipB && y + h > clipY; }
}
