package matsukari.kizuna.client;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;

/** Which player is doing which emote, and what that does to the model. */
public final class EmotePlayer {
    /** Seconds it takes to move into an emote and out of it. */
    private static final float FADE = 0.22F;
    private static final float RAD = (float) Math.PI / 180;

    public static final class Playing {
        public final Emote emote;
        private final long start;
        private long stop;

        public Playing(Emote emote) {
            this.emote = emote;
            start = System.nanoTime();
        }

        public float time() { return (System.nanoTime() - start) / 1e9F; }

        /** 0 is the pose of the game, 1 the pose of the emote. */
        float weight() {
            float t = time(), w = Math.min(1, t / FADE);
            if (!emote.loop) w = Math.min(w, (emote.length - t) / FADE);
            if (stop != 0) w = Math.min(w, 1 - (System.nanoTime() - stop) / 1e9F / FADE);
            return Math.max(0, w);
        }

        public boolean over() { return time() > FADE && weight() <= 0; }

        public void stop() { if (stop == 0) stop = System.nanoTime(); }

        public boolean stopping() { return stop != 0; }
    }

    private static final Map<UUID, Playing> PLAYING = new ConcurrentHashMap<>();
    /** Parts of the model the game never puts back by itself, as they were before the first emote. */
    private static final Map<ModelBiped, float[]> DIRTY = new WeakHashMap<>();

    private EmotePlayer() {}

    /** @param id an empty or unknown id stops the current one */
    public static void set(UUID player, String id) {
        Emote e = Emote.get(id);
        if (e != null) {
            PLAYING.put(player, new Playing(e));
        } else {
            Playing p = PLAYING.get(player);
            if (p != null) p.stop();
        }
    }

    public static Playing get(UUID player) { return PLAYING.get(player); }

    static void tick() { PLAYING.values().removeIf(Playing::over); }

    static void clear() { PLAYING.clear(); }

    private static ModelRenderer[] parts(ModelBiped m) {
        return new ModelRenderer[] {m.bipedBody, m.bipedHead, m.bipedRightArm, m.bipedLeftArm, m.bipedRightLeg, m.bipedLeftLeg};
    }

    private static Entity posing;

    /** Called at the start of ModelBiped.setRotationAngles, see {@link matsukari.kizuna.asm.Transformer}. */
    public static void begin(Entity entity) { posing = entity; }

    /** Called at its end. */
    public static void pose(ModelBiped m) {
        Entity entity = posing;
        posing = null;
        // plain check first: this runs for every zombie and skeleton
        if (PLAYING.isEmpty() && DIRTY.isEmpty()) return;
        reset(m);
        if (!(entity instanceof AbstractClientPlayer)) return;
        Playing p = PLAYING.get(entity.getUniqueID());
        if (p != null) apply(m, p.emote.sample(p.time()), p.weight());
    }

    /** Puts back what {@link #apply} changed and the game does not set again on its own. */
    public static void reset(ModelBiped m) {
        float[] saved = DIRTY.remove(m);
        if (saved == null) return;
        int i = 0;
        for (ModelRenderer r : parts(m)) {
            r.rotationPointX = saved[i++];
            // the height of the head and the legs changes when sneaking, and the game has just set it
            if (r == m.bipedBody || r == m.bipedRightArm || r == m.bipedLeftArm) r.rotationPointY = saved[i];
            i++;
            if (r == m.bipedBody || r == m.bipedHead) r.rotationPointZ = saved[i];
            i++;
        }
        m.bipedBody.rotateAngleZ = 0;
        m.bipedHead.rotateAngleZ = 0;
        copy(m);
    }

    public static void apply(ModelBiped m, Map<String, Float> c, float w) {
        if (w <= 0) return;
        if (!DIRTY.containsKey(m)) {
            float[] saved = new float[18];
            int i = 0;
            for (ModelRenderer r : parts(m)) {
                saved[i++] = r.rotationPointX;
                saved[i++] = r.rotationPointY;
                saved[i++] = r.rotationPointZ;
            }
            DIRTY.put(m, saved);
        }
        turn(m.bipedHead, c, "head", w);
        turn(m.bipedRightArm, c, "rArm", w);
        turn(m.bipedLeftArm, c, "lArm", w);
        turn(m.bipedRightLeg, c, "rLeg", w);
        turn(m.bipedLeftLeg, c, "lLeg", w);
        Float twist = c.get("body.y");
        if (twist != null) m.bipedBody.rotateAngleY = mix(m.bipedBody.rotateAngleY, twist * RAD, w);
        float bx = c.getOrDefault("bend.x", 0F) * RAD * w, bz = c.getOrDefault("bend.z", 0F) * RAD * w;
        if (bx != 0 || bz != 0) bend(m, bx, bz);
        copy(m);
    }

    /** Leans everything above the hips. The body part hangs from the neck, so its joint has to travel. */
    private static void bend(ModelBiped m, float bx, float bz) {
        float sx = (float) Math.sin(bx), cx = (float) Math.cos(bx), sz = (float) Math.sin(bz), cz = (float) Math.cos(bz);
        for (ModelRenderer r : new ModelRenderer[] {m.bipedBody, m.bipedHead, m.bipedRightArm, m.bipedLeftArm}) {
            float x = r.rotationPointX, y = r.rotationPointY - 12, z = r.rotationPointZ;
            float y1 = y * cx - z * sx, z1 = y * sx + z * cx;
            r.rotationPointX = x * cz - y1 * sz;
            r.rotationPointY = x * sz + y1 * cz + 12;
            r.rotationPointZ = z1;
            if (r != m.bipedHead) r.rotateAngleX += bx;
            r.rotateAngleZ += bz;
        }
    }

    private static void turn(ModelRenderer r, Map<String, Float> c, String part, float w) {
        Float x = c.get(part + ".x"), y = c.get(part + ".y"), z = c.get(part + ".z");
        if (x != null) r.rotateAngleX = mix(r.rotateAngleX, x * RAD, w);
        if (y != null) r.rotateAngleY = mix(r.rotateAngleY, y * RAD, w);
        if (z != null) r.rotateAngleZ = mix(r.rotateAngleZ, z * RAD, w);
    }

    private static float mix(float a, float b, float w) { return a + (b - a) * w; }

    private static void copy(ModelBiped m) {
        ModelBiped.copyModelAngles(m.bipedHead, m.bipedHeadwear);
    }

    /** Moves the whole body. The axes are x right, y up, and the player faces -z. Units are blocks. */
    public static void transform(Emote e, Map<String, Float> c, float w) {
        float x = c.getOrDefault("root.x", 0F), y = c.getOrDefault("root.y", 0F), z = c.getOrDefault("root.z", 0F);
        GlStateManager.translate(-x * w / 16, y * w / 16, z * w / 16);
        float pitch = c.getOrDefault("root.pitch", 0F), yaw = c.getOrDefault("root.yaw", 0F), roll = c.getOrDefault("root.roll", 0F);
        // a full turn is where it started: nothing to undo while fading out
        if (w < 1) {
            pitch = Math.abs(pitch) == 360 ? 0 : pitch;
            yaw = yaw % 360 == 0 ? 0 : yaw;
        }
        GlStateManager.translate(0, e.pivot / 16, 0);
        GlStateManager.rotate(yaw * w, 0, 1, 0);
        GlStateManager.rotate(pitch * w, 1, 0, 0);
        GlStateManager.rotate(roll * w, 0, 0, 1);
        GlStateManager.translate(0, -e.pivot / 16, 0);
    }

    // ---- players in the world ----

    private static boolean pushed;

    static void beforeRender(AbstractClientPlayer p, double x, double y, double z, float partial) {
        afterRender(); // in case another mod swallowed the end of the last one
        Playing e = PLAYING.get(p.getUniqueID());
        if (e == null) return;
        float yaw = p.prevRenderYawOffset + net.minecraft.util.math.MathHelper.wrapDegrees(p.renderYawOffset - p.prevRenderYawOffset) * partial;
        GlStateManager.pushMatrix();
        pushed = true;
        GlStateManager.translate(x, y, z);
        GlStateManager.rotate(180 - yaw, 0, 1, 0);
        transform(e.emote, e.emote.sample(e.time()), e.weight());
        GlStateManager.rotate(yaw - 180, 0, 1, 0);
        GlStateManager.translate(-x, -y, -z);
    }

    static void afterRender() {
        if (!pushed) return;
        pushed = false;
        GlStateManager.popMatrix();
    }

    // ---- our own player ----

    private static int previousView = -1;
    private static double startX, startZ;

    /** Starts or stops an emote of our own player and tells everyone. */
    public static void play(String id) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null) return;
        boolean start = Emote.get(id) != null;
        if (start && (mc.player.isRiding() || mc.player.isElytraFlying() || mc.player.isPlayerSleeping())) return;
        if (!start && get(mc.player.getUniqueID()) == null) return;
        set(mc.player.getUniqueID(), id);
        Looks.sendEmote(start ? id : "");
        if (start) {
            startX = mc.player.posX;
            startZ = mc.player.posZ;
            if (Config.emoteCamera && mc.gameSettings.thirdPersonView == 0) {
                previousView = 0;
                mc.gameSettings.thirdPersonView = 2;
            }
        }
    }

    static void tickSelf() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null) {
            previousView = -1;
            return;
        }
        Playing p = get(mc.player.getUniqueID());
        if (p != null && !p.stopping()) {
            double dx = mc.player.posX - startX, dz = mc.player.posZ - startZ;
            boolean moved = !p.emote.walk && (dx * dx + dz * dz > 0.04 || mc.player.movementInput.jump) || mc.player.isSneaking();
            if (moved || mc.player.hurtTime > 0 || mc.player.isSwingInProgress || mc.player.isRiding() || mc.player.isDead) play("");
        }
        if ((p == null || p.stopping()) && previousView >= 0) {
            // only if the player did not choose another camera meanwhile
            if (mc.gameSettings.thirdPersonView == 2) mc.gameSettings.thirdPersonView = previousView;
            previousView = -1;
        }
    }
}
