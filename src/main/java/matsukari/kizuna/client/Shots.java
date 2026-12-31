package matsukari.kizuna.client;

import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import matsukari.kizuna.net.Threads;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

/** The screenshots folder: files, thumbnails and what can be done with them. */
public final class Shots {
    public static final class Shot {
        public final File file;
        public final long time;
        public boolean favorite;

        Shot(File file) {
            this.file = file;
            time = file.lastModified();
        }
    }

    /** A picture on its way to the screen. */
    public static final class Picture {
        public ResourceLocation texture;
        public int width, height;
        /** Size of the file, not of the texture. */
        public int fullWidth, fullHeight;
        public boolean failed;
        private boolean dropped;
    }

    public static final int THUMB = 320;
    private static final int CACHE = 96;

    /** Newest request first: what is on screen now matters more than what has scrolled by. */
    private static final ThreadPoolExecutor LOADER = new ThreadPoolExecutor(2, 2, 10, TimeUnit.SECONDS, new LinkedBlockingDeque<Runnable>() {
        @Override
        public boolean offer(Runnable r) { return offerFirst(r); }
    }, r -> Threads.daemon("Kizuna pictures", r));

    private static final Map<File, Picture> THUMBS = new LinkedHashMap<File, Picture>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<File, Picture> e) {
            if (size() <= CACHE) return false;
            drop(e.getValue());
            return true;
        }
    };

    private Shots() {}

    public static File folder() { return new File(Minecraft.getMinecraft().gameDir, "screenshots"); }

    private static File favoritesFile() { return new File(folder(), "kizuna-favorites.txt"); }

    /** Newest first. */
    public static List<Shot> list() {
        File[] files = folder().listFiles((d, n) -> n.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(png|jpe?g)"));
        if (files == null) return new ArrayList<>();
        Set<String> favorites = new HashSet<>();
        try {
            if (favoritesFile().exists()) favorites.addAll(Files.readAllLines(favoritesFile().toPath(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            Threads.LOG.warn("The favorite screenshots could not be read", e);
        }
        List<Shot> out = new ArrayList<>();
        for (File f : files) {
            Shot s = new Shot(f);
            s.favorite = favorites.contains(f.getName());
            out.add(s);
        }
        out.sort((a, b) -> a.time != b.time ? Long.compare(b.time, a.time) : b.file.getName().compareTo(a.file.getName()));
        return out;
    }

    public static void saveFavorites(List<Shot> shots) {
        List<String> names = new ArrayList<>();
        for (Shot s : shots) if (s.favorite) names.add(s.file.getName());
        try {
            Files.write(favoritesFile().toPath(), names, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Threads.LOG.warn("The favorite screenshots could not be saved", e);
        }
    }

    public static Picture thumb(File f) { return THUMBS.computeIfAbsent(f, x -> load(x, THUMB)); }

    /** Loads a picture no bigger than {@code max} pixels per side. Give it back with {@link #drop}. */
    public static Picture load(File f, int max) {
        Picture p = new Picture();
        LOADER.execute(() -> {
            try {
                if (p.dropped) return;
                BufferedImage i = read(f, max, p);
                Minecraft.getMinecraft().addScheduledTask(() -> {
                    if (p.dropped) return;
                    p.width = i.getWidth();
                    p.height = i.getHeight();
                    p.texture = Images.texture("picture", i, false);
                });
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                Threads.LOG.warn("Could not show {}: {}", f.getName(), e.toString());
                p.failed = true;
            }
        });
        return p;
    }

    private static BufferedImage read(File f, int max, Picture p) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(f)) {
            java.util.Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("not an image");
            ImageReader r = readers.next();
            try {
                r.setInput(in, true, true);
                int w = r.getWidth(0), h = r.getHeight(0);
                p.fullWidth = w;
                p.fullHeight = h;
                float k = Math.min(1, (float) max / Math.max(w, h));
                // skipping pixels saves memory; the last step down to size is smooth
                int skip = Math.max(1, (int) (1 / k / 2));
                ImageReadParam param = r.getDefaultReadParam();
                param.setSourceSubsampling(skip, skip, 0, 0);
                BufferedImage i = r.read(0, param);
                return Images.scale(i, Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), true);
            } finally {
                r.dispose();
            }
        }
    }

    public static void drop(Picture p) {
        if (p == null) return;
        p.dropped = true;
        Images.free(p.texture);
        p.texture = null;
    }

    public static void dropAll() {
        for (Picture p : THUMBS.values()) drop(p);
        THUMBS.clear();
    }

    /** To the trash when this version of Java knows how, for good otherwise. */
    public static boolean delete(Shot s) {
        Picture p = THUMBS.remove(s.file);
        drop(p);
        try {
            java.lang.reflect.Method trash = java.awt.Desktop.class.getMethod("moveToTrash", File.class);
            if (java.awt.Desktop.isDesktopSupported() && (Boolean) trash.invoke(java.awt.Desktop.getDesktop(), s.file)) return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Java 8, or a system without a trash
        }
        return s.file.delete();
    }

    /** @param done hears whether it worked, on the main thread */
    public static void copy(Shot s, Consumer<Boolean> done) {
        ClientSocial.inBackground("Kizuna clipboard", () -> {
            boolean ok = false;
            try {
                BufferedImage i = ImageIO.read(s.file), rgb = new BufferedImage(i.getWidth(), i.getHeight(), BufferedImage.TYPE_INT_RGB);
                rgb.createGraphics().drawImage(i, 0, 0, null);
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new Clip(rgb, s.file), null);
                ok = true;
            } catch (IOException | RuntimeException | LinkageError e) {
                Threads.LOG.warn("The clipboard is not available", e);
            }
            boolean result = ok;
            Minecraft.getMinecraft().addScheduledTask(() -> done.accept(result));
        });
    }

    /** The picture for chats and editors, and the file for folders. */
    private static final class Clip implements Transferable {
        private final BufferedImage image;
        private final File file;

        Clip(BufferedImage image, File file) {
            this.image = image;
            this.file = file;
        }

        @Override
        public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[] {DataFlavor.imageFlavor, DataFlavor.javaFileListFlavor}; }

        @Override
        public boolean isDataFlavorSupported(DataFlavor f) { return Arrays.asList(getTransferDataFlavors()).contains(f); }

        @Override
        public Object getTransferData(DataFlavor f) throws UnsupportedFlavorException {
            if (f.equals(DataFlavor.imageFlavor)) return image;
            if (f.equals(DataFlavor.javaFileListFlavor)) return new ArrayList<>(Arrays.asList(file));
            throw new UnsupportedFlavorException(f);
        }
    }

    static void taken(BufferedImage image) {
        if (!Config.screenshotPreview) return;
        // the event may come from another thread in some mods, and the image is still going to be written
        BufferedImage small = Images.scale(image, THUMB, Math.max(1, THUMB * image.getHeight() / image.getWidth()), true);
        Minecraft.getMinecraft().addScheduledTask(() -> Notifications.picture(Images.texture("picture", small, false), small.getWidth(), small.getHeight()));
    }
}
