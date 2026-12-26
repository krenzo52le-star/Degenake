package com.degenake.client;

import com.degenake.Degenake;
import com.degenake.EntityInterceptor;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.Map;
import java.util.Random;

public class RenderInterceptor extends Render<EntityInterceptor> {
    private static final ResourceLocation MODEL = new ResourceLocation(Degenake.ID, "models/interceptor.obj");
    private static final ResourceLocation TEXTURE = new ResourceLocation(Degenake.ID, "textures/interceptor.png");
    private Map<String, Integer> lists;
    private final FloatBuffer matrix = GLAllocation.createDirectFloatBuffer(16);
    private final ModelPlayer steve = new ModelPlayer(0F, false);
    private final Random jitter = new Random();

    public RenderInterceptor(RenderManager manager) {
        super(manager);
        shadowSize = 0;
    }

    @Override
    public void doRender(EntityInterceptor e, double x, double y, double z, float yaw, float pt) {
        if (lists == null) lists = ObjParts.load(MODEL);
        int phase = e.getPhase();
        if (phase == EntityInterceptor.STEVE) {
            steve(x, y, z, e.rotationYaw, e.ticksExisted, 0.02F, 0, 0);
            return;
        }
        if (e.husk != null) {
            float t = phase == EntityInterceptor.HATCH ? (e.hatchAge + pt) / 20F : 99;
            float bend = 28 * smooth(0, 0.9F, t), fall = smooth(3.0F, 4.1F, t);
            steve(x + e.husk[0] - (e.lastTickPosX + (e.posX - e.lastTickPosX) * pt),
                    y + e.husk[1] - (e.lastTickPosY + (e.posY - e.lastTickPosY) * pt),
                    z + e.husk[2] - (e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * pt),
                    e.huskYaw, e.ticksExisted, t < 3 ? 0.04F : 0, bend * (1 - fall), fall);
        }
        if (e.pose.isEmpty()) return;
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y, (float) z);
        GlStateManager.scale(0.0625F, 0.0625F, 0.0625F);
        GlStateManager.enableRescaleNormal();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        bindTexture(TEXTURE);
        for (Map.Entry<String, float[]> part : e.pose.entrySet()) {
            Integer id = lists.get(part.getKey());
            if (id == null) continue;
            float[] m = part.getValue(), b = e.prevPose.getOrDefault(part.getKey(), m);
            float[] n = new float[12];
            for (int i = 0; i < 12; i++) n[i] = b[i] + (m[i] - b[i]) * pt;
            matrix.clear();
            matrix.put(new float[]{n[0], n[4], n[8], 0, n[1], n[5], n[9], 0,
                    n[2], n[6], n[10], 0, n[3], n[7], n[11], 1});
            matrix.flip();
            GlStateManager.pushMatrix();
            GlStateManager.multMatrix(matrix);
            GlStateManager.callList(id);
            GlStateManager.popMatrix();
        }
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
    }

    private static float smooth(float a, float b, float t) {
        float v = Math.max(0, Math.min(1, (t - a) / (b - a)));
        return v * v * (3 - 2 * v);
    }

    /** The ordinary Steve: trembling, then doubling over, then lying empty. */
    private void steve(double x, double y, double z, float yaw, int tick, float shake, float bend, float fall) {
        jitter.setSeed(tick * 341873128712L);
        bindTexture(DefaultPlayerSkin.getDefaultSkinLegacy());
        GlStateManager.pushMatrix();
        GlStateManager.translate(x + (jitter.nextFloat() - 0.5F) * shake * 2, y,
                z + (jitter.nextFloat() - 0.5F) * shake * 2);
        GlStateManager.rotate(180 - yaw, 0, 1, 0);
        GlStateManager.scale(-0.9375F, -0.9375F, 0.9375F);
        GlStateManager.translate(0, -1.501F, 0);
        GlStateManager.enableRescaleNormal();
        GlStateManager.translate(0, 1.5F - 0.12F * fall, 0);
        GlStateManager.rotate(90 * fall, 1, 0, 0);
        GlStateManager.scale(1, 1, 1 - 0.45F * fall);
        GlStateManager.translate(0, -1.5F, 0);
        float unit = 0.0625F;
        steve.bipedRightLeg.render(unit);
        steve.bipedLeftLeg.render(unit);
        GlStateManager.translate(0, 0.75F, 0);               // bends at the waist
        GlStateManager.rotate(bend, 1, 0, 0);
        GlStateManager.translate(0, -0.75F, 0);
        steve.bipedHead.rotateAngleZ = (jitter.nextFloat() - 0.5F) * shake * 6;
        steve.bipedHead.render(unit);
        steve.bipedBody.render(unit);
        steve.bipedRightArm.render(unit);
        steve.bipedLeftArm.render(unit);
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityInterceptor entity) {
        return TEXTURE;
    }
}
