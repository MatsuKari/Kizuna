package matsukari.kizuna.client;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;

import matsukari.kizuna.net.Threads;
import net.minecraft.client.resources.I18n;

/** One animation of {@code assets/kizuna/emotes.json}: key frames for the joints of the player model. */
public final class Emote {
    private static Map<String, Emote> all = Collections.emptyMap();

    public String id;
    public float length;
    public boolean loop;
    /** Only the upper body moves, so it goes on while walking. */
    public boolean walk;
    /** Height, in pixels, of the point the whole body turns around. */
    public float pivot;
    private Map<String, float[][]> channels;

    static void load() {
        Map<String, Emote> map = new LinkedHashMap<>();
        try (InputStreamReader in = new InputStreamReader(Emote.class.getResourceAsStream("/assets/kizuna/emotes.json"), StandardCharsets.UTF_8)) {
            for (Emote e : new Gson().fromJson(in, Emote[].class)) map.put(e.id, e);
        } catch (IOException | RuntimeException e) {
            Threads.LOG.error("The emotes could not be read", e);
        }
        all = map;
    }

    public static Emote get(String id) { return all.get(id); }

    public static List<Emote> list() { return new ArrayList<>(all.values()); }

    public String title() { return I18n.format("kizuna.emote." + id); }

    /** @return the pose, by channel, {@code seconds} after the start */
    public Map<String, Float> sample(float seconds) {
        float t = loop ? seconds % length : Math.min(seconds, length);
        Map<String, Float> out = new HashMap<>();
        for (Map.Entry<String, float[][]> e : channels.entrySet()) out.put(e.getKey(), value(e.getValue(), t));
        return out;
    }

    private static float value(float[][] keys, float t) {
        if (t <= keys[0][0]) return keys[0][1];
        for (int i = 1; i < keys.length; i++) {
            float[] a = keys[i - 1], b = keys[i];
            if (t >= b[0]) continue;
            float f = (t - a[0]) / (b[0] - a[0]);
            return a[1] + (b[1] - a[1]) * f * f * (3 - 2 * f);
        }
        return keys[keys.length - 1][1];
    }
}
