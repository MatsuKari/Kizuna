package matsukari.kizuna.client;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ImageBufferDownload;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/** Skins and capes as images, files and textures. */
final class Images {
    private Images() {}

    static BufferedImage read(byte[] png) throws IOException {
        BufferedImage i = ImageIO.read(new ByteArrayInputStream(png));
        if (i == null) throw new IOException("not an image");
        return i;
    }

    /** Also drops everything that is not pixels: text, dates, color profiles. */
    static byte[] png(BufferedImage i) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(i, "png", o);
        return o.toByteArray();
    }

    static BufferedImage scale(BufferedImage i, int w, int h, boolean smooth) {
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = o.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, smooth ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(i, 0, 0, w, h, null);
        g.dispose();
        return o;
    }

    /** @throws IOException when the size is not one of a skin */
    static byte[] skin(byte[] file) throws IOException {
        BufferedImage i = read(file);
        if (i.getWidth() != 64 || i.getHeight() != 64 && i.getHeight() != 32) throw new IOException("size");
        return png(scale(i, 64, i.getHeight(), false));
    }

    /** Accepts 64x32 and its multiples, 22x17 and 46x22 (old formats), and shrinks whatever is too big to share. */
    static byte[] cape(byte[] file) throws IOException {
        BufferedImage i = read(file);
        int w = i.getWidth(), h = i.getHeight();
        if (w % 22 == 0 && h == w / 22 * 17 || w % 46 == 0 && h == w / 46 * 22) {
            int k = w % 22 == 0 && h == w / 22 * 17 ? w / 22 : w / 46;
            BufferedImage o = new BufferedImage(64 * k, 32 * k, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = o.createGraphics();
            g.drawImage(i, 0, 0, null);
            g.dispose();
            i = o;
            w = 64 * k;
            h = 32 * k;
        }
        if (w < 64 || w % 64 != 0 || h * 2 != w) throw new IOException("size");
        for (int s = Math.min(w, 1024); ; s /= 2) {
            byte[] b = png(scale(i, s, s / 2, s < w && s > 64));
            if (b.length < 13_000 || s <= 64) return b;
        }
    }

    /** Slim skins leave the last two columns of the arm empty. */
    static boolean looksSlim(BufferedImage i) {
        return i.getHeight() == 64 && i.getRGB(54, 20) >>> 24 == 0 && i.getRGB(55, 31) >>> 24 == 0;
    }

    /** Main thread only. */
    static ResourceLocation texture(String name, BufferedImage i, boolean skin) {
        if (skin) i = new ImageBufferDownload().parseUserSkin(i);
        return Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("kizuna_" + name, new DynamicTexture(i));
    }

    static void free(ResourceLocation r) {
        if (r != null) Minecraft.getMinecraft().getTextureManager().deleteTexture(r);
    }
}
