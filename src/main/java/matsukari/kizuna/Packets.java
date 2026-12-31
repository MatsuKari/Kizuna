package matsukari.kizuna;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.handshake.NetworkDispatcher;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

/** Emotes and looks inside one server: the server only passes them on to the players that have the mod. */
public final class Packets {
    public static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(Kizuna.ID);
    /** Both images together have to fit one packet to the server, which Minecraft limits to 32767 bytes. */
    public static final int MAX_LOOK = 31_000;
    private static final int MAX_CAPE_WIDTH = 1024;

    private static final Map<UUID, Look> LOOKS = new ConcurrentHashMap<>();
    private static final Map<UUID, long[]> LIMITS = new ConcurrentHashMap<>();

    private Packets() {}

    static void register() {
        CHANNEL.registerMessage(OnHello.class, Hello.class, 0, Side.CLIENT);
        CHANNEL.registerMessage(OnLook.class, Look.class, 1, Side.CLIENT);
        CHANNEL.registerMessage(OnEmote.class, Emote.class, 2, Side.CLIENT);
        CHANNEL.registerMessage(TakeLook.class, Look.class, 3, Side.SERVER);
        CHANNEL.registerMessage(TakeEmote.class, Emote.class, 4, Side.SERVER);
        MinecraftForge.EVENT_BUS.register(new Packets());
    }

    /** The server has the mod too. */
    public static class Hello implements IMessage {
        @Override
        public void fromBytes(ByteBuf buf) {}

        @Override
        public void toBytes(ByteBuf buf) {}
    }

    /** Skin and cape chosen in the wardrobe, as PNG; empty arrays mean "whatever the account has". */
    public static class Look implements IMessage {
        public UUID player = new UUID(0, 0);
        public boolean slim;
        public byte[] skin = new byte[0], cape = new byte[0];

        @Override
        public void fromBytes(ByteBuf buf) {
            player = new UUID(buf.readLong(), buf.readLong());
            slim = buf.readBoolean();
            skin = bytes(buf);
            cape = bytes(buf);
        }

        private static byte[] bytes(ByteBuf buf) {
            int n = buf.readUnsignedShort();
            if (n > MAX_LOOK || n > buf.readableBytes()) throw new IllegalArgumentException("bad image");
            byte[] b = new byte[n];
            buf.readBytes(b);
            return b;
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeLong(player.getMostSignificantBits()).writeLong(player.getLeastSignificantBits()).writeBoolean(slim);
            buf.writeShort(skin.length).writeBytes(skin);
            buf.writeShort(cape.length).writeBytes(cape);
        }

        public boolean valid() {
            return skin.length + cape.length <= MAX_LOOK && (skin.length == 0 || png(skin, 64, false)) && (cape.length == 0 || png(cape, MAX_CAPE_WIDTH, true));
        }

        /** Reads only the size from the header, so nobody can make us unpack a huge image. */
        private static boolean png(byte[] b, int maxWidth, boolean cape) {
            if (b.length < 33) return false;
            ByteBuffer h = ByteBuffer.wrap(b);
            if (h.getLong() != 0x89504E470D0A1A0AL) return false;
            h.position(16);
            int w = h.getInt(), t = h.getInt();
            return w >= 64 && w <= maxWidth && w % 64 == 0 && (t * 2 == w || !cape && t == w);
        }
    }

    /** An emote starts, or stops when the name is empty. */
    public static class Emote implements IMessage {
        public UUID player = new UUID(0, 0);
        public String emote = "";

        @Override
        public void fromBytes(ByteBuf buf) {
            player = new UUID(buf.readLong(), buf.readLong());
            byte[] b = new byte[Math.min(buf.readUnsignedByte(), 32)];
            buf.readBytes(b);
            emote = new String(b, StandardCharsets.UTF_8);
        }

        @Override
        public void toBytes(ByteBuf buf) {
            byte[] b = emote.getBytes(StandardCharsets.UTF_8);
            buf.writeLong(player.getMostSignificantBits()).writeLong(player.getLeastSignificantBits()).writeByte(b.length).writeBytes(b);
        }
    }

    private static boolean hasMod(EntityPlayerMP p) {
        if (p.connection == null) return false;
        NetworkDispatcher d = NetworkDispatcher.get(p.connection.netManager);
        return d != null && d.getModList().containsKey(Kizuna.ID);
    }

    private static void toOthers(EntityPlayerMP from, IMessage m) {
        for (EntityPlayerMP p : from.getServer().getPlayerList().getPlayers()) if (p != from && hasMod(p)) CHANNEL.sendTo(m, p);
    }

    /** A bucket of ten messages that refills one per second. */
    private static boolean allowed(EntityPlayerMP p) {
        long now = System.currentTimeMillis();
        long[] b = LIMITS.computeIfAbsent(p.getUniqueID(), u -> new long[] {10, now});
        long refill = (now - b[1]) / 1000;
        if (refill > 0) {
            b[0] = Math.min(10, b[0] + refill);
            b[1] = now;
        }
        return b[0]-- > 0 || (b[0] = 0) > 0;
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP) || !hasMod((EntityPlayerMP) event.player)) return;
        EntityPlayerMP p = (EntityPlayerMP) event.player;
        CHANNEL.sendTo(new Hello(), p);
        for (Look l : LOOKS.values()) if (!l.player.equals(p.getUniqueID())) CHANNEL.sendTo(l, p);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LOOKS.remove(event.player.getUniqueID());
        LIMITS.remove(event.player.getUniqueID());
    }

    public static class TakeLook implements IMessageHandler<Look, IMessage> {
        @Override
        public IMessage onMessage(Look m, MessageContext ctx) {
            EntityPlayerMP p = ctx.getServerHandler().player;
            if (!m.valid()) return null;
            p.getServer().addScheduledTask(() -> {
                if (!allowed(p)) return;
                m.player = p.getUniqueID();
                LOOKS.put(m.player, m);
                toOthers(p, m);
            });
            return null;
        }
    }

    public static class TakeEmote implements IMessageHandler<Emote, IMessage> {
        @Override
        public IMessage onMessage(Emote m, MessageContext ctx) {
            EntityPlayerMP p = ctx.getServerHandler().player;
            p.getServer().addScheduledTask(() -> {
                if (!allowed(p)) return;
                m.player = p.getUniqueID();
                toOthers(p, m);
            });
            return null;
        }
    }

    public static class OnHello implements IMessageHandler<Hello, IMessage> {
        @Override
        public IMessage onMessage(Hello m, MessageContext ctx) {
            FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(() -> Kizuna.proxy.onHello());
            return null;
        }
    }

    public static class OnLook implements IMessageHandler<Look, IMessage> {
        @Override
        public IMessage onMessage(Look m, MessageContext ctx) {
            if (m.valid()) FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(() -> Kizuna.proxy.onLook(m));
            return null;
        }
    }

    public static class OnEmote implements IMessageHandler<Emote, IMessage> {
        @Override
        public IMessage onMessage(Emote m, MessageContext ctx) {
            FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(() -> Kizuna.proxy.onEmote(m));
            return null;
        }
    }
}
