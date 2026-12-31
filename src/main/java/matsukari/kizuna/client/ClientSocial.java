package matsukari.kizuna.client;

import java.io.File;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import io.netty.channel.ChannelFuture;
import matsukari.kizuna.net.Friend;
import matsukari.kizuna.net.Social;
import matsukari.kizuna.net.Threads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiWorldSelection;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.resources.I18n;
import net.minecraft.network.NetworkSystem;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.GameType;
import net.minecraft.world.storage.WorldSummary;
import net.minecraftforge.fml.client.FMLClientHandler;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

/** Connects {@link Social} with the running game, and shares worlds. */
public final class ClientSocial implements Social.Game {
    private static final ClientSocial INSTANCE = new ClientSocial();
    private static final java.lang.reflect.Field ENDPOINTS = ReflectionHelper.findField(NetworkSystem.class, "endpoints", "field_151274_e");

    private static Social social;

    private volatile String[] activity = {"menu", ""};
    private volatile String uuid = "";
    private volatile int port;
    private volatile boolean sharing, openToFriends = true;
    private Runnable afterLoading;

    private ClientSocial() {}

    static void init(File account) {
        INSTANCE.uuid = Looks.ownId().toString();
        try {
            social = new Social(account, INSTANCE);
            social.start();
        } catch (Exception e) {
            Threads.LOG.error("The friend list is not available", e);
        }
    }

    /** Null only if the identity could not be read or created. */
    public static Social get() { return social; }

    @Override
    public String playerName() { return Minecraft.getMinecraft().getSession().getUsername(); }

    @Override
    public String playerUuid() { return uuid; }

    @Override
    public String[] activity() { return activity; }

    @Override
    public int hostPort() { return sharing ? port : 0; }

    @Override
    public boolean openToFriends() { return openToFriends; }

    @Override
    public Social.Settings settings() { return Config.NETWORK; }

    public static boolean isSharing() { return INSTANCE.hostPort() != 0; }

    public static boolean isOpenToFriends() { return INSTANCE.openToFriends; }

    public static void setOpenToFriends(boolean open) {
        INSTANCE.openToFriends = open;
        social.refresh();
    }

    static void tick() {
        if (social == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        ClientSocial s = INSTANCE;
        IntegratedServer server = mc.getIntegratedServer();
        if (mc.world == null || mc.player == null) {
            if (s.sharing) {
                s.sharing = false;
                social.stopHosting();
            }
            s.port = 0;
        } else {
            s.port = mc.isIntegratedServerRunning() && server != null && server.getPublic() ? lanPort(server) : 0;
            if (s.afterLoading != null && mc.isIntegratedServerRunning()) {
                Runnable r = s.afterLoading;
                s.afterLoading = null;
                r.run();
            }
        }
        String[] now;
        if (mc.world == null || mc.player == null) now = new String[] {"menu", ""};
        else if (mc.isIntegratedServerRunning() && server != null) now = new String[] {s.hostPort() != 0 ? "host" : "single", server.getWorldName()};
        else {
            ServerData d = mc.getCurrentServerData();
            now = new String[] {"multi", d != null && d.serverIP.startsWith("127.0.0.1:") ? d.serverName : ""};
        }
        // friends look for this id among the players around them
        s.uuid = (mc.player != null ? mc.player.getUniqueID() : Looks.ownId()).toString();
        if (!now[0].equals(s.activity[0]) || !now[1].equals(s.activity[1])) {
            s.activity = now;
            social.refresh();
        }
    }

    private static int lanPort(IntegratedServer server) {
        try {
            List<?> endpoints = (List<?>) ENDPOINTS.get(server.getNetworkSystem());
            synchronized (endpoints) {
                for (Object o : endpoints) {
                    SocketAddress a = ((ChannelFuture) o).channel().localAddress();
                    if (a instanceof InetSocketAddress) return ((InetSocketAddress) a).getPort();
                }
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        return 0;
    }

    // ---- hosting ----

    /** Loads a world and opens it to friends as soon as we are in it. */
    public static void host(WorldSummary world, GameType mode, boolean cheats, boolean open, Collection<Friend> invite) {
        INSTANCE.afterLoading = () -> share(mode, cheats, open, invite);
        FMLClientHandler.instance().tryLoadExistingWorld(new GuiWorldSelection(new GuiMainMenu()), world);
    }

    static void forgetPendingHost() { INSTANCE.afterLoading = null; }

    /** Opens the world we are in. */
    public static boolean share(GameType mode, boolean cheats, boolean open, Collection<Friend> invite) {
        Minecraft mc = Minecraft.getMinecraft();
        IntegratedServer server = mc.getIntegratedServer();
        if (server == null || mc.player == null) return false;
        if (!server.getPublic() && server.shareToLAN(mode, cheats) == null) {
            Notifications.add(I18n.format("kizuna.host.failed"), "", Notifications.ALERT);
            return false;
        }
        INSTANCE.port = lanPort(server);
        INSTANCE.openToFriends = open;
        INSTANCE.sharing = true;
        for (Friend f : invite) social.invite(f, null);
        social.refresh();
        Notifications.add(I18n.format("kizuna.host.started"), server.getWorldName(), Notifications.HOST);
        return true;
    }

    /** The world stays open in the local network, as the game has no way back from that, but friends have to leave. */
    public static void stopSharing() {
        INSTANCE.sharing = false;
        social.stopHosting();
    }

    // ---- joining ----

    /** Leaves the current world and connects to {@code address}. */
    public static void connect(String address, String title) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world != null) {
            mc.world.sendQuittingDisconnectingPacket();
            mc.loadWorld((WorldClient) null);
        }
        FMLClientHandler.instance().setupServerList();
        FMLClientHandler.instance().connectToServer(new GuiMainMenu(), new ServerData(title, address, false));
    }

    /** Address of the public server we are on, or null. */
    public static String serverAddress() {
        ServerData d = Minecraft.getMinecraft().getCurrentServerData();
        if (d == null || Minecraft.getMinecraft().world == null || Minecraft.getMinecraft().isIntegratedServerRunning()) return null;
        return d.serverIP.startsWith("127.0.0.1") || d.serverIP.startsWith("localhost") ? null : d.serverIP;
    }

    // ---- news ----

    @Override
    public void event(Social.Event event, Friend friend, String text) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            String name = friend.displayName();
            switch (event) {
                case EMOTE:
                    try {
                        if (Config.showEmotes && mc.world != null) EmotePlayer.set(UUID.fromString(friend.uuid), text);
                    } catch (IllegalArgumentException ignored) {
                        // not a player id
                    }
                    break;
                case MESSAGE:
                    if (!matsukari.kizuna.client.ui.SocialScreen.isReading(friend)) Notifications.add(name, text, Notifications.CHAT);
                    break;
                case INVITE:
                    Notifications.add(name, I18n.format(text == null ? "kizuna.news.invite" : "kizuna.news.invite_server"), Notifications.HOST);
                    break;
                case JOINED:
                    Notifications.add(name, I18n.format("kizuna.news.joined"), Notifications.HOST);
                    break;
                default:
                    Notifications.add(name, I18n.format("kizuna.news." + event.name().toLowerCase(java.util.Locale.ROOT)), Notifications.FRIEND);
            }
        });
    }

    public static List<Friend> friends() {
        List<Friend> out = new ArrayList<>();
        if (social != null) for (Friend f : social.list()) if (f.relation == Friend.Relation.FRIEND) out.add(f);
        return out;
    }

    /** Messages, requests and invites that have not been seen. */
    public static int pending() {
        int n = 0;
        if (social != null) {
            for (Friend f : social.list()) {
                if (f.relation == Friend.Relation.INCOMING || f.relation == Friend.Relation.FRIEND && (f.unread > 0 || f.invitedMe)) n++;
            }
        }
        return n;
    }

    public static void inBackground(String name, Runnable r) { Threads.daemon(name, r).start(); }

    /** @param failed receives a translation key; both callbacks run on the main thread */
    public static void join(Friend f, Consumer<String> progress, Consumer<Integer> joined, Consumer<String> failed) {
        Minecraft mc = Minecraft.getMinecraft();
        inBackground("Kizuna join", () -> {
            try {
                int p = social.join(f, step -> mc.addScheduledTask(() -> progress.accept("kizuna.join." + step)));
                mc.addScheduledTask(() -> joined.accept(p));
            } catch (Social.JoinException e) {
                mc.addScheduledTask(() -> failed.accept("kizuna.join.error." + e.reason));
            }
        });
    }
}
