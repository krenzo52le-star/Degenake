package com.degenake.client;

import com.degenake.Degenake;
import com.degenake.EntityIkiris;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.Map;

public class RenderIkiris extends Render<EntityIkiris> {
    private static final ResourceLocation MODEL = new ResourceLocation(Degenake.ID, "models/ikiris.obj");
    private static final ResourceLocation TEXTURE = new ResourceLocation(Degenake.ID, "textures/ikiris.png");
    /** model units to pixels: about five and a half blocks tall */
    public static final float SCALE = 0.815F;
    private Map<String, Integer> lists;
    private final FloatBuffer matrix = GLAllocation.createDirectFloatBuffer(16);

    public RenderIkiris(RenderManager manager) {
        super(manager);
        shadowSize = 0.5F;
    }

    @Override
    public void doRender(EntityIkiris e, double x, double y, double z, float yaw, float pt) {
        if (lists == null) lists = ObjParts.load(MODEL);
        if (e.pose.isEmpty()) return;
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y, (float) z);
        float body = e.prevRenderYawOffset
                + net.minecraft.util.math.MathHelper.wrapDegrees(e.renderYawOffset - e.prevRenderYawOffset) * pt;
        GlStateManager.rotate(180 - body, 0, 1, 0);
        GlStateManager.scale(SCALE / 16, SCALE / 16, SCALE / 16);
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

    @Override
    protected ResourceLocation getEntityTexture(EntityIkiris entity) {
        return TEXTURE;
    }
}
