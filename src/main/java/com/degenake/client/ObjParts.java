package com.degenake.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Loads an OBJ file into one display list per named part. */
final class ObjParts {
    static Map<String, Integer> load(ResourceLocation model) {
        Map<String, Integer> lists = new HashMap<>();
        List<float[]> v = new ArrayList<>(), vt = new ArrayList<>(), vn = new ArrayList<>();
        Map<String, List<int[]>> groups = new HashMap<>();
        List<int[]> current = null;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                Minecraft.getMinecraft().getResourceManager().getResource(model).getInputStream(),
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
            throw new RuntimeException("Cannot load " + model, e);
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
        return lists;
    }

    private static float[] parse(String[] t) {
        float[] r = new float[t.length - 1];
        for (int i = 1; i < t.length; i++) r[i - 1] = Float.parseFloat(t[i]);
        return r;
    }
}
