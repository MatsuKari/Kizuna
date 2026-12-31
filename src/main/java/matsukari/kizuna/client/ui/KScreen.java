package matsukari.kizuna.client.ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

/** A window in the middle of the screen with a title bar, over the game or over a dark background. */
public abstract class KScreen extends GuiScreen {
    protected static final int BAR = 22;

    protected final Ui ui = new Ui();
    protected final GuiScreen parent;
    private final List<Ui.Field> fields = new ArrayList<>();
    private final String title;
    private int click = -1, wheel;
    /** The window, set before {@link #content}. */
    protected int x, y, w, h;
    private String status;
    private int statusColor;
    private long statusUntil;

    protected KScreen(GuiScreen parent, String title) {
        this.parent = parent;
        this.title = title;
    }

    protected static String tr(String key, Object... args) { return I18n.format("kizuna." + key, args); }

    /** Language of the game, not of the computer, for dates. */
    protected static java.util.Locale locale() {
        String[] l = game().gameSettings.language.split("_");
        return new java.util.Locale(l[0], l.length > 1 ? l[1].toUpperCase(java.util.Locale.ROOT) : "");
    }

    protected Ui.Field field(String hint, int max) {
        Ui.Field f = new Ui.Field(hint, max);
        fields.add(f);
        return f;
    }

    protected int maxWidth() { return 460; }

    protected int maxHeight() { return 280; }

    /** Draws the inside of the window. */
    protected abstract void content();

    /** Something on top of everything else; the rest does not react while it is open. */
    protected boolean hasDialog() { return false; }

    protected void dialog() {}

    /** @return true if the key was used */
    protected boolean key(char c, int key) { return false; }

    protected void enter(Ui.Field f) {}

    /** One line of news at the bottom of the window. */
    public void status(String text, boolean good) {
        status = text;
        statusColor = good ? Ui.GREEN : Ui.RED;
        statusUntil = System.currentTimeMillis() + 6000;
    }

    @Override
    public void initGui() { Keyboard.enableRepeatEvents(true); }

    @Override
    public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }

    @Override
    public boolean doesGuiPauseGame() { return false; }

    @Override
    public void updateScreen() { for (Ui.Field f : fields) f.box.updateCursorCounter(); }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partial) {
        if (mc.world != null) drawRect(0, 0, width, height, 0xB0101013);
        else drawRect(0, 0, width, height, 0xFF0E0E11);
        ui.begin(click, wheel);
        click = -1;
        wheel = 0;
        w = Math.min(maxWidth(), ui.width - 16);
        h = Math.min(maxHeight(), ui.height - 16);
        x = (ui.width - w) / 2;
        y = (ui.height - h) / 2;
        boolean dialog = hasDialog();
        ui.block(dialog);
        ui.box(x - 1, y - 1, w + 2, h + 2, Ui.PANEL, Ui.EDGE);
        ui.rect(x, y, w, BAR, Ui.BAR);
        ui.rect(x, y + BAR, w, 1, Ui.LINE);
        ui.text(title, x + 26, y + 7, Ui.TEXT);
        boolean leave = ui.button(x + 3, y + 3, 16, 16, null, Ui.LEFT, 0, true);
        content();
        if (dialog) {
            ui.block(false);
            net.minecraft.client.renderer.GlStateManager.translate(0, 0, 350);
            ui.rect(0, 0, ui.width, ui.height, 0xA0000000);
            dialog();
        }
        if (status != null && System.currentTimeMillis() < statusUntil) {
            net.minecraft.client.renderer.GlStateManager.translate(0, 0, 40);
            String s = ui.trim(status, w - 30);
            int sw = ui.font.getStringWidth(s) + 16, sx = x + (w - sw) / 2, sy = y + h - 22;
            ui.box(sx, sy, sw, 16, 0xFF0F0F12, statusColor);
            ui.text(s, sx + 8, sy + 4, Ui.TEXT);
        }
        ui.end();
        if (leave) back();
    }

    protected void back() {
        mc.displayGuiScreen(parent != null || mc.world != null ? parent : new GuiMainMenu());
        if (mc.currentScreen == null) mc.setIngameFocus();
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (button == 0 || button == 1) click = button;
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        wheel += Mouse.getEventDWheel();
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (!key(c, key)) back();
            return;
        }
        for (Ui.Field f : fields) {
            if (!f.focused()) continue;
            if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) enter(f);
            else f.key(c, key);
            return;
        }
        key(c, key);
    }

    /** A box for a dialog, centered. @return {x, y} of its inside */
    protected int[] dialogBox(int dw, int dh, String heading) {
        int dx = (ui.width - dw) / 2, dy = (ui.height - dh) / 2;
        ui.box(dx, dy, dw, dh, Ui.PANEL, Ui.EDGE);
        ui.text(ui.trim(heading, dw - 20), dx + 10, dy + 9, Ui.TEXT);
        return new int[] {dx + 10, dy + 24};
    }

    protected void openFolder(java.io.File f) {
        f.mkdirs();
        net.minecraft.util.Util.EnumOS os = net.minecraft.util.Util.getOSType();
        String[] cmd = os == net.minecraft.util.Util.EnumOS.WINDOWS ? new String[] {"explorer.exe", f.getAbsolutePath()}
            : os == net.minecraft.util.Util.EnumOS.OSX ? new String[] {"/usr/bin/open", f.getAbsolutePath()} : new String[] {"xdg-open", f.getAbsolutePath()};
        try {
            Runtime.getRuntime().exec(cmd);
        } catch (IOException e) {
            status(f.getAbsolutePath(), false);
        }
    }

    protected static Minecraft game() { return Minecraft.getMinecraft(); }
}
