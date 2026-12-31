package matsukari.kizuna.client.ui;

import java.util.ArrayList;
import java.util.List;

import matsukari.kizuna.client.ClientSocial;
import matsukari.kizuna.client.Config;
import matsukari.kizuna.client.Emote;
import matsukari.kizuna.client.EmotePlayer;
import matsukari.kizuna.client.Looks;
import matsukari.kizuna.client.PlayerView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** Our player on the left of the main menu and of the pause menu, and the buttons on the right. */
public final class MenuExtras {
    /** Far from the ids other mods use. */
    private static final int FIRST_ID = 0x4B5A00;

    private static EmotePlayer.Playing emote;

    /** A real button of the game, so it works with whatever other mods do to the menu. */
    private static final class MenuButton extends GuiButton {
        private final int icon;
        private final boolean compact;

        MenuButton(int n, int x, int y, int w, String label, int icon) {
            super(FIRST_ID + n, x, y, w, 20, label);
            this.icon = icon;
            compact = w <= 20;
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY, float partial) {
            if (!visible) return;
            hovered = mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
            Ui ui = new Ui();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            int fill = hovered ? Ui.HOVER : Ui.ITEM;
            ui.rect(x, y, width, height, 0xFF000000);
            ui.rect(x + 1, y + 1, width - 2, height - 2, fill);
            ui.rect(x + 1, y + 1, width - 2, 1, Ui.lighter(fill));
            ui.rect(x + 1, y + height - 3, width - 2, 2, Ui.darker(fill));
            ui.icon(icon, compact ? x + 4 : x + width - 17, y + 4, hovered ? 0xFFFFFFFF : 0xFFD8D8DE);
            if (!compact) ui.text(ui.trim(displayString, width - 24), x + 6, y + 6, hovered ? 0xFFFFFFFF : Ui.TEXT);
            if (id == FIRST_ID + 1) {
                int n = ClientSocial.pending();
                if (n > 0) {
                    String s = n > 9 ? "9+" : "" + n;
                    int bw = ui.font.getStringWidth(s) + 5;
                    ui.rect(x + width - bw + 3, y - 3, bw, 11, Ui.RED);
                    ui.text(s, x + width - bw + 6, y - 1, 0xFFFFFFFF);
                }
            }
        }
    }

    private static boolean applies(GuiScreen s) { return s instanceof GuiMainMenu || s instanceof GuiIngameMenu; }

    /** Left edge of the column in the middle, where the buttons of the game are. */
    private static int column(GuiScreen s) { return s.width / 2 - 100; }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onInit(GuiScreenEvent.InitGuiEvent.Post e) {
        GuiScreen s = e.getGui();
        if (!applies(s) || !Config.menuButtons) return;
        boolean main = s instanceof GuiMainMenu;
        int free = s.width - (column(s) + 200);
        // the space next to the buttons, or just icons when the window is narrow
        int w = Math.min(84, free - 12);
        boolean compact = w < 60;
        if (compact) w = 20;
        int x = column(s) + 200 + (free - w) / 2, top = main ? s.height / 4 + 48 - 12 : s.height / 4 + 8;
        String[] labels = {main ? "host" : "invite", "social", "wardrobe", "pictures", "settings"};
        int[] icons = {Ui.HOST, Ui.FRIENDS, Ui.SHIRT, Ui.IMAGE, Ui.SETTINGS};
        // a guest has no world to share
        int first = !main && !s.mc.isIntegratedServerRunning() ? 1 : 0;
        for (int i = first; i < labels.length; i++) {
            e.getButtonList().add(new MenuButton(i, x, top + (i - first) * 24, w, I18n.format("kizuna.menu." + labels[i]), icons[i]));
        }
    }

    @SubscribeEvent
    public void onAction(GuiScreenEvent.ActionPerformedEvent.Pre e) {
        if (!(e.getButton() instanceof MenuButton)) return;
        GuiScreen s = e.getGui();
        s.mc.getSoundHandler().playSound(net.minecraft.client.audio.PositionedSoundRecord.getMasterRecord(net.minecraft.init.SoundEvents.UI_BUTTON_CLICK, 1));
        e.setCanceled(true);
        switch (e.getButton().id - FIRST_ID) {
            case 0: s.mc.displayGuiScreen(new HostScreen(s)); break;
            case 1: s.mc.displayGuiScreen(new SocialScreen(s)); break;
            case 2: s.mc.displayGuiScreen(new WardrobeScreen(s)); break;
            case 3: s.mc.displayGuiScreen(new PicturesScreen(s)); break;
            case 4: s.mc.displayGuiScreen(new SettingsScreen(s)); break;
            default:
        }
    }

    /** {center x, feet y, height}, or null when there is no room. */
    private static int[] place(GuiScreen s) {
        int free = column(s) - (s instanceof GuiMainMenu ? 24 : 0); // the language button sticks out
        if (!Config.menuPlayer || free < 56) return null;
        int height = Math.min(Math.min(120, free * 3 / 2), s.height / 2);
        return new int[] {free / 2, s.height / 4 + 48 + (s instanceof GuiMainMenu ? 40 : 24) + height / 2, height};
    }

    @SubscribeEvent
    public void onDraw(GuiScreenEvent.DrawScreenEvent.Post e) {
        GuiScreen s = e.getGui();
        int[] p = applies(s) ? place(s) : null;
        if (p == null) return;
        if (emote != null && emote.over()) emote = null;
        float dx = e.getMouseX() - p[0], dy = e.getMouseY() - (p[1] - p[2] * 0.85F);
        float yaw = (float) Math.toDegrees(Math.atan(dx / 90)), pitch = (float) Math.toDegrees(Math.atan(dy / 90));
        Looks.Look look = Looks.own();
        PlayerView.draw(look, p[0], p[1], p[2], 14 - yaw * 0.35F, yaw * 0.5F - 8, pitch * 0.6F, emote);
        String name = s.mc.getSession().getUsername();
        int w = s.mc.fontRenderer.getStringWidth(name), y = p[1] - p[2] - 14;
        GlStateManager.enableBlend();
        GuiScreen.drawRect(p[0] - w / 2 - 3, y - 2, p[0] + w / 2 + 3, y + 10, 0x60000000);
        s.mc.fontRenderer.drawStringWithShadow(name, p[0] - w / 2, y, 0xFFFFFFFF);
        GlStateManager.enableDepth();
        GlStateManager.color(1, 1, 1, 1);
    }

    /** Poke the player and it does something. */
    @SubscribeEvent
    public void onMouse(GuiScreenEvent.MouseInputEvent.Pre e) {
        GuiScreen s = e.getGui();
        if (!applies(s) || !org.lwjgl.input.Mouse.getEventButtonState() || org.lwjgl.input.Mouse.getEventButton() != 0) return;
        int[] p = place(s);
        if (p == null || emote != null) return;
        int mx = org.lwjgl.input.Mouse.getEventX() * s.width / s.mc.displayWidth, my = s.height - org.lwjgl.input.Mouse.getEventY() * s.height / s.mc.displayHeight - 1;
        if (Math.abs(mx - p[0]) > p[2] / 4 || my > p[1] || my < p[1] - p[2]) return;
        List<Emote> quick = new ArrayList<>();
        for (Emote x : Emote.list()) if (!x.loop) quick.add(x);
        if (!quick.isEmpty()) emote = new EmotePlayer.Playing(quick.get((int) (Math.random() * quick.size())));
    }
}
