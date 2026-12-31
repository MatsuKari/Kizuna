package matsukari.kizuna.client;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import matsukari.kizuna.net.Threads;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

/** The skins and capes on this computer, shared by every instance, and which ones are being worn. */
public final class Wardrobe {
    /** One skin or cape of the library. */
    public static final class Item {
        /** File name, {@code #name} for a cape that comes with the mod, or {@code @id} for one of the account. */
        public String key, title;
        public boolean slim, favorite;
        public byte[] png;
        public ResourceLocation texture;
        /** Capes of the account only. */
        public String accountId;
    }

    private static final class Saved {
        String skin, cape;
        boolean slim, noCape;
        Map<String, Boolean> slimSkins = new HashMap<>(), favorites = new HashMap<>();
    }

    private static final String[] INCLUDED = {"kizuna", "sakura", "tsuki", "nami", "kitsune", "hikari"};
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static File home;
    private static File state;
    private static Saved saved = new Saved();
    private static List<Item> skins = new ArrayList<>(), capes = new ArrayList<>(), accountCapes = new ArrayList<>();
    private static byte[] skin, cape;
    private static volatile boolean busy;

    private Wardrobe() {}

    static void init(File home, File account) {
        Wardrobe.home = home;
        state = new File(account, "outfit.json");
        skinFolder().mkdirs();
        capeFolder().mkdirs();
        try {
            if (state.exists()) {
                Saved s = GSON.fromJson(new String(Files.readAllBytes(state.toPath()), StandardCharsets.UTF_8), Saved.class);
                if (s != null) saved = s;
                if (saved.slimSkins == null) saved.slimSkins = new HashMap<>();
                if (saved.favorites == null) saved.favorites = new HashMap<>();
            }
        } catch (IOException | RuntimeException e) {
            Threads.LOG.error("The saved outfit could not be read", e);
        }
        refresh();
        skin = png(skins, saved.skin);
        cape = png(capes, saved.cape);
        Looks.ownChanged();
    }

    public static File skinFolder() { return new File(home, "skins"); }

    public static File capeFolder() { return new File(home, "capes"); }

    private static byte[] png(List<Item> from, String key) {
        for (Item i : from) if (i.key.equals(key)) return i.png;
        return null;
    }

    private static void save() {
        try {
            File tmp = new File(state.getPath() + ".tmp");
            Files.write(tmp.toPath(), GSON.toJson(saved).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), state.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Threads.LOG.error("The outfit could not be saved", e);
        }
    }

    static byte[] skinBytes() { return skin; }

    static byte[] capeBytes() { return cape; }

    static boolean slim() { return saved.slim; }

    public static boolean noCape() { return saved.noCape; }

    public static boolean busy() { return busy; }

    public static List<Item> skins() { return skins; }

    public static List<Item> capes() { return capes; }

    public static List<Item> accountCapes() { return accountCapes; }

    public static boolean wearsSkin(Item i) { return i.key.equals(saved.skin); }

    public static boolean wearsCape(Item i) { return i.key.equals(saved.cape); }

    public static boolean usesAccountSkin() { return saved.skin == null; }

    /** Reads both folders again. Main thread, because it makes textures. */
    public static void refresh() {
        skins = merge(skins, files(skinFolder()), true);
        List<Item> before = new ArrayList<>(capes), included = new ArrayList<>();
        for (String name : INCLUDED) {
            Item old = find(before, "#" + name);
            if (old == null) {
                try (InputStream in = Wardrobe.class.getResourceAsStream("/assets/kizuna/textures/capes/" + name + ".png")) {
                    old = new Item();
                    old.key = "#" + name;
                    old.title = Character.toUpperCase(name.charAt(0)) + name.substring(1);
                    java.awt.image.BufferedImage i = javax.imageio.ImageIO.read(in);
                    old.png = Images.png(i);
                    old.texture = Images.texture("cape", i, false);
                } catch (IOException | RuntimeException e) {
                    Threads.LOG.error("Cape {} is missing", name, e);
                    continue;
                }
            }
            before.remove(old);
            included.add(old);
        }
        List<Item> own = merge(before, files(capeFolder()), false);
        own.addAll(included);
        capes = own;
    }

    private static Item find(List<Item> in, String key) {
        for (Item i : in) if (i.key.equals(key)) return i;
        return null;
    }

    private static File[] files(File dir) {
        File[] f = dir.listFiles((d, n) -> n.toLowerCase(java.util.Locale.ROOT).endsWith(".png"));
        if (f == null) return new File[0];
        Arrays.sort(f, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return f;
    }

    private static List<Item> merge(List<Item> old, File[] files, boolean isSkin) {
        List<Item> out = new ArrayList<>();
        for (File f : files) {
            Item i = find(old, f.getName());
            if (i == null) {
                try {
                    if (f.length() > 4 << 20) throw new IOException("size");
                    byte[] raw = Files.readAllBytes(f.toPath());
                    i = new Item();
                    i.png = isSkin ? Images.skin(raw) : Images.cape(raw);
                    java.awt.image.BufferedImage image = Images.read(i.png);
                    i.key = f.getName();
                    i.title = f.getName().substring(0, f.getName().length() - 4);
                    i.slim = isSkin && saved.slimSkins.getOrDefault(i.key, Images.looksSlim(image));
                    i.texture = Images.texture(isSkin ? "skin" : "cape", image, isSkin);
                } catch (IOException | RuntimeException e) {
                    Threads.LOG.warn("{} is not a {}: {}", f.getName(), isSkin ? "skin" : "cape", e.toString());
                    continue;
                }
            } else {
                old.remove(i);
            }
            i.favorite = saved.favorites.getOrDefault(i.key, false);
            out.add(i);
        }
        for (Item i : old) Images.free(i.texture);
        out.sort((a, b) -> a.favorite != b.favorite ? (a.favorite ? -1 : 1) : a.title.compareToIgnoreCase(b.title));
        return out;
    }

    public static void favorite(Item i) {
        i.favorite = !i.favorite;
        saved.favorites.put(i.key, i.favorite);
        save();
        refresh();
    }

    public static void setSlim(Item i, boolean slim) {
        i.slim = slim;
        saved.slimSkins.put(i.key, slim);
        save();
        if (wearsSkin(i)) {
            saved.slim = slim;
            Looks.ownChanged();
        }
    }

    public static void delete(Item i, boolean isSkin) {
        new File(isSkin ? skinFolder() : capeFolder(), i.key).delete();
        refresh();
    }

    private static String fileName(File dir, String name) {
        String base = name.replaceAll("[^\\w\\- ]", "_").trim();
        if (base.isEmpty()) base = "skin";
        String n = base + ".png";
        for (int i = 2; new File(dir, n).exists(); i++) n = base + " " + i + ".png";
        return n;
    }

    /** Copies the skin of another player into the library. */
    public static void addFromPlayer(String player, Consumer<String> result) {
        if (!player.matches("\\w{2,16}")) {
            result.accept("bad_name");
            return;
        }
        run(result, () -> {
            MojangApi.Skin s = MojangApi.skinOf(player);
            byte[] png = Images.skin(s.png);
            String n = fileName(skinFolder(), s.name);
            Files.write(new File(skinFolder(), n).toPath(), png);
            saved.slimSkins.put(n, s.slim);
            return "added";
        }, () -> {
            save();
            refresh();
        });
    }

    private interface Job {
        String run() throws IOException;
    }

    /** @param result gets the suffix of a translation key, on the main thread */
    private static void run(Consumer<String> result, Job job, Runnable then) {
        if (busy) return;
        busy = true;
        Threads.daemon("Kizuna wardrobe", () -> {
            String r;
            try {
                r = job.run();
            } catch (MojangApi.HttpException e) {
                Threads.LOG.warn("Account service: {}", e.getMessage());
                r = e.code == 401 || e.code == 403 ? "no_account" : e.code == 404 || e.code == 204 ? "not_found" : e.code == 429 ? "too_fast" : "failed";
            } catch (IOException | RuntimeException e) {
                Threads.LOG.warn("Account service", e);
                r = "failed";
            }
            String f = r;
            Minecraft.getMinecraft().addScheduledTask(() -> {
                busy = false;
                then.run();
                result.accept(f);
            });
        }).start();
    }

    /**
     * Wears a skin. It shows at once for everyone with the mod; when the account allows it the skin is also uploaded,
     * and then everyone sees it.
     */
    public static void wearSkin(Item i, Consumer<String> result) {
        saved.skin = i.key;
        saved.slim = i.slim;
        skin = i.png;
        save();
        Looks.ownChanged();
        byte[] png = i.png;
        boolean slim = i.slim;
        run(r -> result.accept(r.equals("uploaded") ? r : r.equals("no_account") ? "local_only" : r.equals("too_fast") ? r : "local_failed"), () -> {
            MojangApi.uploadSkin(png, slim);
            return "uploaded";
        }, () -> {});
    }

    /** Back to the skin of the account. */
    public static void accountSkin() {
        saved.skin = null;
        skin = null;
        save();
        Looks.ownChanged();
        if (Minecraft.getMinecraft().player != null) Looks.forget(Minecraft.getMinecraft().player.getUniqueID());
        Looks.reload(Looks.ownId(), Minecraft.getMinecraft().getSession().getUsername());
    }

    /** @param i null takes the cape off */
    public static void wearCape(Item i, Consumer<String> result) {
        if (i != null && i.accountId != null) {
            run(result, () -> {
                MojangApi.wearCape(i.accountId);
                return "cape_uploaded";
            }, () -> {});
        } else if (i == null && !accountCapes.isEmpty()) {
            run(result, () -> {
                MojangApi.wearCape(null);
                return "cape_off";
            }, () -> {});
        } else {
            result.accept(i == null ? "cape_off" : "cape_local");
        }
        saved.cape = i == null ? null : i.key;
        saved.noCape = i == null;
        cape = i == null ? null : i.png;
        save();
        if (Minecraft.getMinecraft().player != null) Looks.forget(Minecraft.getMinecraft().player.getUniqueID());
        Looks.ownChanged();
    }

    private static boolean asked;

    /** Capes of the account, once per session. */
    public static void loadAccountCapes() {
        if (asked) return;
        asked = true;
        Threads.daemon("Kizuna capes", () -> {
            try {
                List<Item> out = new ArrayList<>();
                List<java.awt.image.BufferedImage> images = new ArrayList<>();
                for (MojangApi.Cape c : MojangApi.capes()) {
                    Item i = new Item();
                    i.key = "@" + c.id;
                    i.accountId = c.id;
                    i.title = c.name;
                    i.png = Images.cape(MojangApi.texture(c.url));
                    images.add(Images.read(i.png));
                    out.add(i);
                }
                Minecraft.getMinecraft().addScheduledTask(() -> {
                    for (int n = 0; n < out.size(); n++) out.get(n).texture = Images.texture("cape", images.get(n), false);
                    accountCapes = Collections.unmodifiableList(out);
                });
            } catch (IOException | RuntimeException e) {
                Threads.LOG.info("No capes from the account: {}", e.toString());
            }
        }).start();
    }
}
