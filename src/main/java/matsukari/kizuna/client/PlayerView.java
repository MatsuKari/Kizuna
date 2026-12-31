package matsukari.kizuna.client;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.util.ResourceLocation;

/** Draws a player in a menu. There may be no world, so there is no entity either: just the model. */
public final class PlayerView {
    private static final float RAD = (float) Math.PI / 180;
    private static ModelPlayer wide, slim;

    private PlayerView() {}

    /**
     * @param x      center
     * @param y      where the feet are
     * @param height of the player, in units of the current matrix
     * @param yaw    0 looks at the viewer
     */
    public static void draw(Looks.Look look, float x, float y, float height, float yaw, float headYaw, float headPitch, EmotePlayer.Playing emote) {
        if (wide == null) {
            wide = new ModelPlayer(0, false);
            slim = new ModelPlayer(0, true);
            wide.isChild = slim.isChild = false;
        }
        ModelPlayer m = look.slim ? slim : wide;
        idle(m, headYaw, headPitch);
        Map<String, Float> pose = emote == null ? null : emote.emote.sample(emote.time());
        if (pose != null) EmotePlayer.apply(m, pose, emote.weight());
        ModelBiped.copyModelAngles(m.bipedBody, m.bipedBodyWear);
        ModelBiped.copyModelAngles(m.bipedRightArm, m.bipedRightArmwear);
        ModelBiped.copyModelAngles(m.bipedLeftArm, m.bipedLeftArmwear);
        ModelBiped.copyModelAngles(m.bipedRightLeg, m.bipedRightLegwear);
        ModelBiped.copyModelAngles(m.bipedLeftLeg, m.bipedLeftLegwear);
        ModelBiped.copyModelAngles(m.bipedHead, m.bipedHeadwear);

        float k = height / 2;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 200);
        // y grows upwards from here on, like in the world, and the player faces us
        GlStateManager.scale(k, -k, k);
        GlStateManager.rotate(180 + yaw, 0, 1, 0);
        if (pose != null) EmotePlayer.transform(emote.emote, pose, emote.weight());

        GlStateManager.pushMatrix();
        GlStateManager.rotate(-yaw + 180, 0, 1, 0);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.popMatrix();
        GlStateManager.scale(-1, -1, 1);
        GlStateManager.translate(0, -1.5F, 0);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableRescaleNormal();
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.disableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        bind(look.skin);
        float s = 0.0625F;
        m.bipedHead.render(s);
        m.bipedBody.render(s);
        m.bipedRightArm.render(s);
        m.bipedLeftArm.render(s);
        m.bipedRightLeg.render(s);
        m.bipedLeftLeg.render(s);
        m.bipedHeadwear.render(s);
        m.bipedBodyWear.render(s);
        m.bipedRightArmwear.render(s);
        m.bipedLeftArmwear.render(s);
        m.bipedRightLegwear.render(s);
        m.bipedLeftLegwear.render(s);
        if (look.cape != null) cape(m, look.cape, s);

        EmotePlayer.reset(m);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.disableTexture2D();
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.enableCull();
        GlStateManager.disableDepth();
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
    }

    private static void bind(ResourceLocation r) { Minecraft.getMinecraft().getTextureManager().bindTexture(r); }

    private static void cape(ModelPlayer m, ResourceLocation cape, float s) {
        bind(cape);
        GlStateManager.pushMatrix();
        m.bipedBody.postRender(s);
        GlStateManager.translate(0, 0, 0.125F);
        GlStateManager.rotate(6 + 1.5F * (float) Math.sin(seconds() * 1.3), 1, 0, 0);
        GlStateManager.rotate(180, 0, 1, 0);
        m.renderCape(s);
        GlStateManager.popMatrix();
    }

    private static double seconds() { return System.nanoTime() / 1e9 % 10_000; }

    private static void idle(ModelPlayer m, float headYaw, float headPitch) {
        float t = (float) seconds();
        float sway = (float) Math.cos(t * 1.8) * 0.05F + 0.05F, swing = (float) Math.sin(t * 1.34) * 0.05F;
        m.bipedHead.rotateAngleX = headPitch * RAD;
        m.bipedHead.rotateAngleY = headYaw * RAD;
        // the game does these on every frame, and there is no game here
        m.bipedHead.setRotationPoint(0, 0, 0);
        m.bipedRightArm.rotationPointZ = m.bipedLeftArm.rotationPointZ = 0;
        m.bipedBody.rotateAngleX = m.bipedBody.rotateAngleY = 0;
        m.bipedRightArm.rotateAngleX = swing;
        m.bipedLeftArm.rotateAngleX = -swing;
        m.bipedRightArm.rotateAngleY = m.bipedLeftArm.rotateAngleY = 0;
        m.bipedRightArm.rotateAngleZ = sway;
        m.bipedLeftArm.rotateAngleZ = -sway;
        m.bipedRightLeg.rotateAngleX = m.bipedLeftLeg.rotateAngleX = 0;
        m.bipedRightLeg.rotateAngleY = m.bipedLeftLeg.rotateAngleY = 0;
        m.bipedRightLeg.rotateAngleZ = m.bipedLeftLeg.rotateAngleZ = 0;
    }
}
