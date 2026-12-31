package matsukari.kizuna.client;

import java.io.File;

import org.lwjgl.input.Keyboard;

import matsukari.kizuna.Kizuna;
import matsukari.kizuna.Packets;
import matsukari.kizuna.client.ui.EmoteWheel;
import matsukari.kizuna.client.ui.MenuExtras;
import matsukari.kizuna.client.ui.PicturesScreen;
import matsukari.kizuna.client.ui.SocialScreen;
import matsukari.kizuna.client.ui.WardrobeScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ScreenshotEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

public class ClientProxy extends Kizuna.Proxy {
    public static final KeyBinding EMOTES = key("emotes", Keyboard.KEY_G), SOCIAL = key("social", Keyboard.KEY_NONE),
        WARDROBE = key("wardrobe", Keyboard.KEY_NONE), PICTURES = key("pictures", Keyboard.KEY_NONE);

    private static KeyBinding key(String name, int code) {
        return new KeyBinding("kizuna.key." + name, KeyConflictContext.IN_GAME, code, "Kizuna");
    }

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        Config.load(event.getSuggestedConfigurationFile());
        Emote.load();
        for (KeyBinding k : new KeyBinding[] {EMOTES, SOCIAL, WARDROBE, PICTURES}) ClientRegistry.registerKeyBinding(k);
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new MenuExtras());
    }

    @Override
    public void init() {
        // shared by every instance, so friends and skins do not have to be added once per modpack
        File home = new File(System.getProperty("kizuna.home", System.getProperty("user.home", ".") + File.separator + ".kizuna"));
        File account = new File(home, "accounts" + File.separator + Looks.ownId());
        Wardrobe.init(home, account);
        ClientSocial.init(account);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (ClientSocial.get() != null) ClientSocial.get().close();
        }, "Kizuna goodbye"));
    }

    @Override
    public void onHello() { Looks.onHello(); }

    @Override
    public void onLook(Packets.Look look) { Looks.onLook(look); }

    @Override
    public void onEmote(Packets.Emote e) {
        if (Config.showEmotes) EmotePlayer.set(e.player, e.emote);
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        EmotePlayer.tick();
        EmotePlayer.tickSelf();
        Looks.tick();
        ClientSocial.tick();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.currentScreen != null) return;
        if (EMOTES.isPressed()) mc.displayGuiScreen(new EmoteWheel());
        else if (SOCIAL.isPressed()) mc.displayGuiScreen(new SocialScreen(null));
        else if (WARDROBE.isPressed()) mc.displayGuiScreen(new WardrobeScreen(null));
        else if (PICTURES.isPressed()) mc.displayGuiScreen(new PicturesScreen(null));
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            Looks.disconnected();
            ClientSocial.forgetPendingHost();
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void beforePlayer(RenderPlayerEvent.Pre e) {
        if (e.getEntityPlayer() instanceof AbstractClientPlayer) {
            EmotePlayer.beforeRender((AbstractClientPlayer) e.getEntityPlayer(), e.getX(), e.getY(), e.getZ(), e.getPartialRenderTick());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void afterPlayer(RenderPlayerEvent.Post e) { EmotePlayer.afterRender(); }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post e) {
        if (e.getType() == RenderGameOverlayEvent.ElementType.ALL) Notifications.draw(false);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onScreen(GuiScreenEvent.DrawScreenEvent.Post e) { Notifications.draw(true); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onScreenshot(ScreenshotEvent e) {
        if (!e.isCanceled()) Shots.taken(e.getImage());
    }
}
