package com.degenake.client;

import com.degenake.Degenake;
import com.degenake.EntityDegenake;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.opengl.GL11;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class RenderDegenake extends Render<EntityDegenake> {
    private static final ResourceLocation MODEL = new ResourceLocation(Degenake.ID, "models/degenake.obj");
    private static final ResourceLocation TEXTURE = new ResourceLocation(Degenake.ID, "textures/degenake.png");
    private final Map<String, Integer> lists = new HashMap<>();
    private final FloatBuffer matrix = GLAllocation.createDirectFloatBuffer(16);

    public RenderDegenake(RenderManager manager) {
        super(manager);
        shadowSize = 0.5F;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    @Override
    public void doRender(EntityDegenake e, double x, double y, double z, float yawIgnored, float pt) {
        if (lists.isEmpty()) load();
        float yaw = e.prevRenderYawOffset
                + MathHelper.wrapDegrees(e.renderYawOffset - e.prevRenderYawOffset) * pt;
        float headYaw = e.prevRotationYawHead
                + MathHelper.wrapDegrees(e.rotationYawHead - e.prevRotationYawHead) * pt;
        float[] weight = new float[Rig.KINDS];
        for (int k = 0; k < weight.length; k++) weight[k] = lerp(e.prevWeight[k], e.weight[k], pt);
        float[][] pose = Rig.build(weight, lerp(e.prevDist, e.dist, pt), lerp(e.prevSpeed, e.speed, pt),
                e.ticksExisted + pt, (e.attackTicks + pt) * 1.2F, lerp(e.prevWall, e.wall, pt),
                -MathHelper.clamp(MathHelper.wrapDegrees(headYaw - yaw), -70, 70));

        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y, (float) z);
        GlStateManager.rotate(180 - yaw, 0, 1, 0);
        GlStateManager.scale(0.0625F, 0.0625F, 0.0625F);
        GlStateManager.enableRescaleNormal();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        bindTexture(TEXTURE);
        if (e.hurtTime > 0) GlStateManager.color(1F, 0.45F, 0.45F, 1F);
        else GlStateManager.color(1F, 1F, 1F, 1F);

        for (int i = 0; i < Rig.PARTS.length; i++) {
            Integer id = lists.get(Rig.PARTS[i]);
            if (id == null) continue;
            boolean eyes = Rig.PARTS[i].equals("eyes");
            float lastX = OpenGlHelper.lastBrightnessX, lastY = OpenGlHelper.lastBrightnessY;
            if (eyes) {                                          // they glow, but dim while it hides
                GlStateManager.disableLighting();
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240F, 240F);
                float glow = e.isFrozen() ? 0.2F : 1F;
                GlStateManager.color(glow, glow, glow, 1F);
            }
            GlStateManager.pushMatrix();
            float[] m = pose[i];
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
                GlStateManager.color(1F, 1F, 1F, 1F);
            }
        }

        GlStateManager.color(1F, 1F, 1F, 1F);
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        super.doRender(e, x, y, z, yawIgnored, pt);
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityDegenake entity) {
        return TEXTURE;
    }

    private void load() {
        List<float[]> v = new ArrayList<>(), vt = new ArrayList<>(), vn = new ArrayList<>();
        Map<String, List<int[]>> groups = new HashMap<>();
        List<int[]> current = null;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                Minecraft.getMinecraft().getResourceManager().getResource(MODEL).getInputStream(),
                StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                String[] t = line.split(" ");
                if (t[0].equals("o")) current = groups.computeIfAbsent(t[1], k -> new ArrayList<>());
                else if (t[0].equals("v")) v.add(parse(t));
                else if (t[0].equals("vt")) vt.add(parse(t));
                else if (t[0].equals("vn")) vn.add(parse(t));
                else if (t[0].equals("f") && current != null) {
                    for (int i = 1; i <= 3; i++) {
                        String[] n = t[i].split("/");
                        current.add(new int[]{Integer.parseInt(n[0]) - 1,
                                Integer.parseInt(n[1]) - 1, Integer.parseInt(n[2]) - 1});
                    }
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Cannot load " + MODEL, e);
        }

        for (Map.Entry<String, List<int[]>> group : groups.entrySet()) {
            int id = GLAllocation.generateDisplayLists(1);
            GlStateManager.glNewList(id, GL11.GL_COMPILE);
            Tessellator tess = Tessellator.getInstance();
            BufferBuilder buf = tess.getBuffer();
            buf.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_TEX_NORMAL);
            for (int[] i : group.getValue()) {
                float[] p = v.get(i[0]), uv = vt.get(i[1]), n = vn.get(i[2]);
                buf.pos(p[0], p[1], p[2]).tex(uv[0], 1F - uv[1]).normal(n[0], n[1], n[2]).endVertex();
            }
            tess.draw();
            GlStateManager.glEndList();
            lists.put(group.getKey(), id);
        }
    }

    private static float[] parse(String[] t) {
        float[] r = new float[t.length - 1];
        for (int i = 1; i < t.length; i++) r[i - 1] = Float.parseFloat(t[i]);
        return r;
    }
}
