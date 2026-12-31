package matsukari.kizuna.client.ui;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import matsukari.kizuna.client.ClientProxy;
import matsukari.kizuna.client.Config;
import matsukari.kizuna.client.Emote;
import matsukari.kizuna.client.EmotePlayer;
import matsukari.kizuna.client.Looks;
import matsukari.kizuna.client.PlayerView;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;

/** Eight emotes around the crosshair. Hold the key, point and let go; or tap the key and click. */
public final class EmoteWheel extends GuiScreen {
    private static final int INNER = 34, OUTER = 112;

    private final Ui ui = new Ui();
    private final long opened = System.currentTimeMillis();
    private final EmotePlayer.Playing[] previews = new EmotePlayer.Playing[8];
    private int hover = -1;
    private boolean released;

    public EmoteWheel() {
        for (int i = 0; i < 8; i++) {
            Emote e = Emote.get(Config.wheel[i]);
            if (e != null) previews[i] = new EmotePlayer.Playing(e);
        }
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partial) {
        ui.begin(-1, 0);
        int cx = ui.width / 2, cy = ui.height / 2, dx = ui.mx - cx, dy = ui.my - cy;
        double distance = Math.sqrt(dx * dx + dy * dy);
        hover = distance < INNER ? -1 : (int) Math.floorMod(Math.round(Math.toDegrees(Math.atan2(dy, dx)) + 90) + 22, 360L) / 45;
        for (int i = 0; i < 8; i++) wedge(cx, cy, i, i == hover && previews[i] != null);
        Looks.Look look = Looks.own();
        for (int i = 0; i < 8; i++) {
            EmotePlayer.Playing p = previews[i];
            if (p == null) continue;
            if (p.over()) previews[i] = p = new EmotePlayer.Playing(p.emote);
            double a = Math.toRadians(i * 45 - 90);
            int px = cx + (int) Math.round(Math.cos(a) * 77), py = cy + (int) Math.round(Math.sin(a) * 77);
            PlayerView.draw(look, px, py + 21, i == hover ? 46 : 40, -18, 0, 0, p);
        }
        GlStateManager.translate(0, 0, 300);
        String label = hover >= 0 && previews[hover] != null ? previews[hover].emote.title() : I18n.format("kizuna.wheel.hint");
        ui.centered(ui.trim(label, INNER * 2 - 6), cx, cy - 4, Ui.TEXT);
        String hint = I18n.format("kizuna.wheel.edit");
        ui.centered(hint, cx, cy + OUTER + 8, Ui.DIM);
        ui.end();
    }

    private static void wedge(int cx, int cy, int i, boolean hot) {
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_TRIANGLE_STRIP, DefaultVertexFormats.POSITION_COLOR);
        int outer = hot ? OUTER + 4 : OUTER;
        for (int s = 0; s <= 12; s++) {
            double a = Math.toRadians(i * 45 - 90 - 21.6 + s * 43.2 / 12), c = Math.cos(a), n = Math.sin(a);
            if (hot) {
                b.pos(cx + c * INNER, cy + n * INNER, 0).color(59, 123, 234, 150).endVertex();
                b.pos(cx + c * outer, cy + n * outer, 0).color(59, 123, 234, 225).endVertex();
            } else {
                b.pos(cx + c * INNER, cy + n * INNER, 0).color(23, 23, 26, 190).endVertex();
                b.pos(cx + c * outer, cy + n * outer, 0).color(23, 23, 26, 215).endVertex();
            }
        }
        Tessellator.getInstance().draw();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1, 1, 1, 1);
    }

    @Override
    public void updateScreen() {
        int code = ClientProxy.EMOTES.getKeyCode();
        boolean down = code < 0 ? org.lwjgl.input.Mouse.isButtonDown(code + 100) : code > 0 && Keyboard.isKeyDown(code);
        if (down || released) return;
        released = true;
        if (System.currentTimeMillis() - opened > 300) choose();
    }

    private void choose() {
        String id = hover >= 0 && previews[hover] != null ? previews[hover].emote.id : null;
        mc.displayGuiScreen(null);
        if (id != null) EmotePlayer.play(id);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (button == 1) mc.displayGuiScreen(new WardrobeScreen(null, WardrobeScreen.EMOTES));
        else choose();
    }
}
