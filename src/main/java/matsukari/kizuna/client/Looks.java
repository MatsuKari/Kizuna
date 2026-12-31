package matsukari.kizuna.client;

import java.io.IOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTexture.Type;

import matsukari.kizuna.Packets;
import matsukari.kizuna.net.Threads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

/** Skins and capes on screen: the ones from Mojang, and the ones chosen in the wardrobe that take their place. */
public final class Looks {
    /** Ready to draw. */
    public static final class Look {
        public ResourceLocation skin, cape;
        public boolean slim;
        private boolean ownSkin, ownCape;

        private void free() {
            if (ownSkin) Images.free(skin);
            if (ownCape) Images.free(cape);
        }
    }

    private static final Map<UUID, Look> OTHERS = new HashMap<>();
    private static final Map<UUID, Look> ACCOUNTS = new HashMap<>();
    private static final java.util.concurrent.ExecutorService LOADER = java.util.concurrent.Executors.newFixedThreadPool(2, r -> Threads.daemon("Kizuna skins", r));
    private static Look mine = new Look();
    private static boolean serverHasMod;

    private Looks() {}

    // ---- our own look ----

    public static UUID ownId() {
        Minecraft mc = Minecraft.getMinecraft();
        GameProfile p = mc.getSession().getProfile();
        return p.getId() != null ? p.getId() : EntityPlayer.getOfflineUUID(mc.getSession().getUsername());
    }

    /** What we look like now, in the menus and in the world. */
    public static Look own() {
        Look account = account(ownId(), Minecraft.getMinecraft().getSession().getUsername()), out = new Look();
        out.skin = mine.skin != null ? mine.skin : account.skin;
        out.slim = mine.skin != null ? mine.slim : account.slim;
        out.cape = mine.cape != null ? mine.cape : Wardrobe.noCape() ? null : account.cape;
        return out;
    }

    /** The wardrobe changed: show it here and tell the server. */
    static void ownChanged() {
        Look old = mine;
        mine = decode("own", Wardrobe.skinBytes(), Wardrobe.capeBytes(), Wardrobe.slim());
        old.free();
        sendOwn();
    }

    private static Look decode(String name, byte[] skin, byte[] cape, boolean slim) {
        Look l = new Look();
        try {
            if (skin != null && skin.length > 0) {
                l.skin = Images.texture(name, Images.read(skin), true);
                l.slim = slim;
                l.ownSkin = true;
            }
            if (cape != null && cape.length > 0) {
                l.cape = Images.texture(name + "_cape", Images.read(cape), false);
                l.ownCape = true;
            }
        } catch (IOException | RuntimeException e) {
            Threads.LOG.warn("Unreadable skin or cape", e);
        }
        return l;
    }

    private static void sendOwn() {
        if (!serverHasMod || Minecraft.getMinecraft().player == null) return;
        Packets.Look m = new Packets.Look();
        byte[] skin = Wardrobe.skinBytes(), cape = Wardrobe.capeBytes();
        if (skin != null) m.skin = skin;
        if (cape != null) m.cape = cape;
        m.slim = Wardrobe.slim();
        if (m.valid()) Packets.CHANNEL.sendToServer(m);
        else Threads.LOG.warn("This skin and cape are too big to share: {} + {} bytes", m.skin.length, m.cape.length);
    }

    static void sendEmote(String id) {
        if (serverHasMod) {
            Packets.Emote m = new Packets.Emote();
            m.emote = id;
            Packets.CHANNEL.sendToServer(m);
        } else if (ClientSocial.get() != null) {
            ClientSocial.get().emote(id);
        }
    }

    // ---- other players of this server ----

    static void onHello() {
        serverHasMod = true;
        if (mine.skin != null || mine.cape != null) sendOwn();
    }

    static void onLook(Packets.Look m) {
        Look old = OTHERS.remove(m.player);
        if (old != null) {
            old.free();
            forget(m.player);
        }
        if (Config.showLooks && (m.skin.length > 0 || m.cape.length > 0)) OTHERS.put(m.player, decode(m.player.toString(), m.skin, m.cape, m.slim));
    }

    static void disconnected() {
        serverHasMod = false;
        for (Look l : OTHERS.values()) l.free();
        OTHERS.clear();
        EmotePlayer.clear();
    }

    private static final java.lang.reflect.Field TEXTURES = ReflectionHelper.findField(NetworkPlayerInfo.class, "playerTextures", "field_187107_a");
    private static final java.lang.reflect.Field LOADED = ReflectionHelper.findField(NetworkPlayerInfo.class, "playerTexturesLoaded", "field_178864_d");
    private static final java.lang.reflect.Field MODEL = ReflectionHelper.findField(NetworkPlayerInfo.class, "skinType", "field_178863_g");

    /** The game loads the real textures whenever it wants, so ours are put on top again every tick. */
    static void tick() {
        NetHandlerPlayClient net = Minecraft.getMinecraft().getConnection();
        if (net == null || Minecraft.getMinecraft().player == null) return;
        UUID self = Minecraft.getMinecraft().player.getUniqueID();
        if (mine.skin != null || mine.cape != null) wear(net.getPlayerInfo(self), mine);
        for (Iterator<Map.Entry<UUID, Look>> i = OTHERS.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<UUID, Look> e = i.next();
            NetworkPlayerInfo info = net.getPlayerInfo(e.getKey());
            if (info != null) wear(info, e.getValue());
        }
    }

    @SuppressWarnings("unchecked")
    private static void wear(NetworkPlayerInfo info, Look l) {
        if (info == null) return;
        try {
            info.getLocationSkin(); // starts loading the rest, a cape for example
            Map<Type, ResourceLocation> t = (Map<Type, ResourceLocation>) TEXTURES.get(info);
            if (l.skin != null && t.put(Type.SKIN, l.skin) != l.skin) MODEL.set(info, l.slim ? "slim" : "default");
            if (l.skin != null) MODEL.set(info, l.slim ? "slim" : "default");
            if (l.cape != null) t.put(Type.CAPE, l.cape);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Goes back to the textures of the account. */
    @SuppressWarnings("unchecked")
    static void forget(UUID player) {
        NetHandlerPlayClient net = Minecraft.getMinecraft().getConnection();
        NetworkPlayerInfo info = net == null ? null : net.getPlayerInfo(player);
        if (info == null) return;
        try {
            ((Map<Type, ResourceLocation>) TEXTURES.get(info)).clear();
            MODEL.set(info, null);
            LOADED.set(info, false);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- skins of accounts ----

    /** Skin and cape of an account. The default skin comes first and the real one when it arrives. */
    public static Look account(UUID id, String name) {
        Look l = ACCOUNTS.get(id);
        if (l != null) return l;
        l = new Look();
        l.skin = DefaultPlayerSkin.getDefaultSkin(id);
        l.slim = DefaultPlayerSkin.getSkinType(id).equals("slim");
        ACCOUNTS.put(id, l);
        reload(id, name);
        return l;
    }

    static void reload(UUID id, String name) {
        if (id.version() != 4) return; // offline names have no skin
        Minecraft mc = Minecraft.getMinecraft();
        Look l = ACCOUNTS.get(id);
        SkinManager.SkinAvailableCallback callback = (Type type, ResourceLocation at, MinecraftProfileTexture t) -> {
            if (type == Type.SKIN) {
                l.skin = at;
                l.slim = "slim".equals(t.getMetadata("model"));
            } else if (type == Type.CAPE) {
                l.cape = at;
            }
        };
        LOADER.submit(() -> {
            GameProfile p = mc.getSessionService().fillProfileProperties(new GameProfile(id, name), false);
            mc.addScheduledTask(() -> mc.getSkinManager().loadProfileTextures(p, callback, false));
        });
    }
}
