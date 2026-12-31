package matsukari.kizuna.client;

import java.util.ArrayDeque;
import java.util.Iterator;

import matsukari.kizuna.client.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

/** Small cards in the top right corner, in the game and in every menu. */
public final class Notifications {
    public static final int CHAT = Ui.CHAT, HOST = Ui.HOST, FRIEND = Ui.FRIENDS, ALERT = Ui.CLOSE;
    private static final float SECONDS = 5, SLIDE = 0.2F;
    private static final int WIDTH = 176, HEIGHT = 30;

    private static final class Card {
        String title, text;
        int icon;
        long start = System.nanoTime();
        ResourceLocation picture;
        int pictureHeight;
        int height() { return picture == null ? HEIGHT : pictureHeight + 6; }
    }

    private static final ArrayDeque<Card> CARDS = new ArrayDeque<>();

    private Notifications() {}

    public static void add(String title, String text, int icon) {
        if (!Config.notifications && icon != ALERT) return;
        Card c = new Card();
        c.title = title;
        c.text = text == null ? "" : text;
        c.icon = icon;
        push(c);
    }

    /** @param texture belongs to the card and is freed with it */
    static void picture(ResourceLocation texture, int w, int h) {
        Card c = new Card();
        c.picture = texture;
        c.pictureHeight = Math.min(120, (WIDTH - 6) * h / Math.max(1, w));
        push(c);
    }

    private static void push(Card c) {
        while (CARDS.size() >= 4) Images.free(CARDS.poll().picture);
        CARDS.add(c);
    }

    /** Called from the HUD, and from the menus when one is open. */
    static void draw(boolean overMenu) {
        if (CARDS.isEmpty() || !overMenu && Minecraft.getMinecraft().currentScreen != null) return;
        Ui ui = Ui.overlay();
        int y = 6;
        for (Iterator<Card> i = CARDS.iterator(); i.hasNext(); ) {
            Card c = i.next();
            float t = (System.nanoTime() - c.start) / 1e9F;
            if (t > SECONDS) {
                Images.free(c.picture);
                i.remove();
                continue;
            }
            float in = Math.max(0, Math.min(1, Math.min(t, SECONDS - t) / SLIDE));
            int x = ui.width - Math.round((WIDTH + 6) * in * (2 - in)), h = c.height();
            ui.box(x, y, WIDTH, h, Ui.PANEL, Ui.EDGE);
            if (c.picture != null) {
                ui.image(c.picture, x + 3, y + 3, WIDTH - 6, h - 6);
            } else {
                ui.rect(x, y, 2, h, c.icon == ALERT ? Ui.RED : Ui.ACCENT);
                ui.icon(c.icon, x + 8, y + 9, 0xFFFFFFFF);
                ui.text(ui.trim(c.title, WIDTH - 32), x + 26, c.text.isEmpty() ? y + 11 : y + 6, Ui.TEXT);
                ui.text(ui.trim(c.text, WIDTH - 32), x + 26, y + 17, Ui.DIM);
            }
            y += h + 4;
        }
        ui.end();
    }
}
