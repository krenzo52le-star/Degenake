package com.degenake.client;

import com.degenake.Degenake;
import com.degenake.EntityShade;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.Map;

public class RenderShade extends Render<EntityShade> {
    private static final ResourceLocation MODEL = new ResourceLocation(Degenake.ID, "models/shade.obj");
    private static final ResourceLocation TEXTURE = new ResourceLocation(Degenake.ID, "textures/shade.png");
    private Map<String, Integer> lists;
    private final FloatBuffer matrix = GLAllocation.createDirectFloatBuffer(16);

    public RenderShade(RenderManager manager) {
        super(manager);
        shadowSize = 0;
    }

    @Override
    public void doRender(EntityShade e, double x, double y, double z, float yaw, float pt) {
        if (lists == null) lists = ObjParts.load(MODEL);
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
            float[] now = part.getValue(), before = e.prevPose.getOrDefault(part.getKey(), now);
            float[] m = new float[12];
            for (int i = 0; i < 12; i++) m[i] = before[i] + (now[i] - before[i]) * pt;
            boolean eyes = part.getKey().equals("eyes");
            float lastX = OpenGlHelper.lastBrightnessX, lastY = OpenGlHelper.lastBrightnessY;
            if (eyes) {
                GlStateManager.disableLighting();
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240F, 240F);
            }
            GlStateManager.pushMatrix();
            matrix.clear();
            matrix.put(new float[]{m[0], m[4], m[8], 0, m[1], m[5], m[9], 0,
                    m[2], m[6], m[10], 0, m[3], m[7], m[11], 1});
            matrix.flip();
            GlStateManager.multMatrix(matrix);
            GlStateManager.callList(id);
            GlStateManager.popMatrix();
            if (eyes) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lastX, lastY);
                GlStateManager.enableLighting();
            }
        }
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        super.doRender(e, x, y, z, yaw, pt);
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityShade entity) {
        return TEXTURE;
    }
}
