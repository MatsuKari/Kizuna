package matsukari.kizuna.client;

import java.io.File;
import java.util.Arrays;

import matsukari.kizuna.net.Social;
import net.minecraftforge.common.config.Configuration;

/** config/kizuna.cfg */
public final class Config {
    public static final String[] DEFAULT_WHEEL = {"wave", "clap", "groove", "laugh", "sit", "facepalm", "cheer", "backflip"};

    public static boolean menuPlayer, menuButtons, emoteCamera, showLooks, showEmotes, notifications, screenshotPreview;
    public static String[] wheel;
    public static final Social.Settings NETWORK = new Social.Settings();

    private static Configuration file;

    private Config() {}

    static void load(File f) {
        file = new Configuration(f);
        read();
    }

    private static void read() {
        menuPlayer = file.getBoolean("menuPlayer", "menu", true, "Show your player next to the buttons of the main menu and of the pause menu.");
        menuButtons = file.getBoolean("menuButtons", "menu", true, "Add the Kizuna buttons to the main menu and to the pause menu.");
        emoteCamera = file.getBoolean("emoteCamera", "emotes", true, "Switch to the front camera while an emote plays.");
        showEmotes = file.getBoolean("showEmotes", "emotes", true, "Show the emotes of other players.");
        wheel = file.getStringList("wheel", "emotes", DEFAULT_WHEEL, "The eight emotes of the wheel.");
        if (wheel.length != 8) wheel = Arrays.copyOf(wheel, 8);
        for (int i = 0; i < 8; i++) if (wheel[i] == null) wheel[i] = "";
        showLooks = file.getBoolean("showLooks", "looks", true, "Show the skins and capes that other players chose in the wardrobe.");
        notifications = file.getBoolean("notifications", "notifications", true, "Show messages, invites and friends that come online in the corner of the screen.");
        screenshotPreview = file.getBoolean("screenshotPreview", "notifications", true, "Show a small preview after taking a screenshot.");
        NETWORK.invisible = file.getBoolean("invisible", "network", false, "Look offline to your friends.");
        NETWORK.brokers = Arrays.asList(file.getStringList("brokers", "network", new String[] {"broker.emqx.io", "broker.hivemq.com", "test.mosquitto.org"},
            "MQTT brokers that carry invites, presence and chat, encrypted so that only your friend can read them.\n"
                + "You and your friends need at least one in common. host, ssl://host:port or tcp://host:port."));
        NETWORK.stun = Arrays.asList(file.getStringList("stun", "network", new String[] {"stun.l.google.com:19302", "stun.cloudflare.com:3478", "stun1.l.google.com:19302"},
            "STUN servers, used to find out your public address before a direct connection."));
        NETWORK.turn = file.getString("turn", "network", "", "Optional TURN server (host:port) for connections that can not be direct. Only one side needs it.");
        NETWORK.turnUser = file.getString("turnUser", "network", "", "User of the TURN server.");
        NETWORK.turnPassword = file.getString("turnPassword", "network", "", "Password of the TURN server.");
        if (file.hasChanged()) file.save();
    }

    public static void set(String category, String key, boolean value) {
        file.getCategory(category).get(key).set(value);
        file.save();
        read();
    }

    public static void set(String category, String key, String value) {
        file.getCategory(category).get(key).set(value);
        file.save();
        read();
    }

    public static void set(String category, String key, String[] value) {
        file.getCategory(category).get(key).set(value);
        file.save();
        read();
    }
}
