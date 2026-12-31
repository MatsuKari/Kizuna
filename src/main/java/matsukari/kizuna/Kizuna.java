package matsukari.kizuna;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

@Mod(modid = Kizuna.ID, name = "Kizuna", version = Tags.VERSION, acceptedMinecraftVersions = "[1.12.2]", acceptableRemoteVersions = "*",
    guiFactory = "matsukari.kizuna.client.ui.ConfigFactory")
public class Kizuna {
    public static final String ID = "kizuna";

    public static class Proxy {
        public void preInit(FMLPreInitializationEvent event) {}

        public void init() {}

        /** Messages from the server; never called on a dedicated server. */
        public void onHello() {}

        public void onLook(Packets.Look look) {}

        public void onEmote(Packets.Emote emote) {}
    }

    @SidedProxy(serverSide = "matsukari.kizuna.Kizuna$Proxy", clientSide = "matsukari.kizuna.client.ClientProxy")
    public static Proxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        Packets.register();
        proxy.preInit(event);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init();
    }
}
