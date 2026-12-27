package com.degenake.client;

import com.degenake.Degenake;
import com.degenake.Journal;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.SoundEvents;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;

import java.io.IOException;

/** Two tabs along the top, a list on the left, the chosen entry on the right. */
public class GuiIndex extends GuiScreen {
    private static final int BACK = 0xF00E1C20, EDGE = 0xFF2E6A70, PANE = 0xFF0A1316, ACTIVE = 0xFF1F5258,
            TEXT = 0xFFD7E4E4, DIM = 0xFF6F8688, DONE = 0xFF7FD68A;
    private static int tab, creature, quest;                   // remembered between openings

    private int left, top, w, h, listW, rowH;

    @Override
    public void initGui() {
        w = Math.min(width - 10, 340);
        h = Math.min(height - 10, 220);
        left = (width - w) / 2;
        top = (height - h) / 2;
        listW = w * 2 / 5;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return true;
    }

    private int count() {
        return tab == 0 ? Journal.CREATURES.length : Journal.QUESTS.length;
    }

    private boolean unlocked(int i) {
        return ((tab == 0 ? Journal.clientMet : Journal.clientDone) & 1 << i) != 0;
    }

    private String title(int i) {
        if (tab == 0) return unlocked(i) ? I18n.format("degenake.creature." + Journal.CREATURES[i] + ".name") : "???";
        return (i + 1) + ". " + I18n.format("degenake.quest." + Journal.QUESTS[i] + ".name");
    }

    private void box(int x, int y, int bw, int bh, int fill) {
        drawRect(x, y, x + bw, y + bh, EDGE);
        drawRect(x + 1, y + 1, x + bw - 1, y + bh - 1, fill);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partial) {
        drawDefaultBackground();
        box(left, top, w, h, BACK);

        int tabW = (w - 30) / 2;
        for (int t = 0; t < 2; t++) {
            int bits = t == 0 ? Journal.clientMet : Journal.clientDone;
            int total = t == 0 ? Journal.CREATURES.length : Journal.QUESTS.length;
            String label = I18n.format(t == 0 ? "degenake.index.creatures" : "degenake.index.quests")
                    + " " + Integer.bitCount(bits) + "/" + total;
            int x = left + 4 + t * (tabW + 2);
            box(x, top + 4, tabW, 18, t == tab ? ACTIVE : PANE);
            drawCenteredString(fontRenderer, label, x + tabW / 2, top + 9, t == tab ? TEXT : DIM);
        }
        box(left + w - 22, top + 4, 18, 18, PANE);
        drawCenteredString(fontRenderer, "X", left + w - 13, top + 9, TEXT);

        int listY = top + 26, listH = h - 30;
        box(left + 4, listY, listW, listH, PANE);
        rowH = Math.min(20, (listH - 4) / count());
        int chosen = tab == 0 ? creature : quest;
        for (int i = 0; i < count(); i++) {
            int y = listY + 2 + i * rowH;
            if (i == chosen) drawRect(left + 5, y, left + 3 + listW, y + rowH, ACTIVE);
            int colour = !unlocked(i) ? (tab == 0 ? DIM : TEXT) : tab == 0 ? TEXT : DONE;
            fontRenderer.drawString(fontRenderer.trimStringToWidth(title(i), listW - 8), left + 8,
                    y + (rowH - 8) / 2, colour);
        }

        int x = left + listW + 8, rw = w - listW - 12;
        box(x, listY, rw, listH, PANE);
        int tx = x + 6, ty = listY + 6, tw = rw - 12;
        fontRenderer.drawSplitString(title(chosen), tx, ty, tw, TEXT);
        ty += fontRenderer.getWordWrappedHeight(title(chosen), tw) + 4;

        String text;
        if (tab == 0) {
            if (unlocked(chosen)) {
                int size = Math.max(32, Math.min(64, listH - 118));
                mc.getTextureManager().bindTexture(new ResourceLocation(Degenake.ID,
                        "textures/index/" + Journal.CREATURES[chosen] + ".png"));
                GlStateManager.color(1, 1, 1, 1);
                drawModalRectWithCustomSizedTexture(x + (rw - size) / 2, ty, 0, 0, size, size, size, size);
                ty += size + 4;
                text = I18n.format("degenake.creature." + Journal.CREATURES[chosen] + ".text");
            } else {
                text = I18n.format("degenake.index.unknown");
            }
        } else {
            text = I18n.format("degenake.quest." + Journal.QUESTS[chosen] + ".text");
        }
        fontRenderer.drawSplitString(text, tx, ty, tw, tab == 0 && !unlocked(chosen) ? DIM : TEXT);
        if (tab == 1) {
            fontRenderer.drawString(I18n.format(unlocked(chosen) ? "degenake.index.complete" : "degenake.index.open"),
                    tx, listY + listH - 14, unlocked(chosen) ? DONE : DIM);
        }
        super.drawScreen(mouseX, mouseY, partial);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        super.mouseClicked(mouseX, mouseY, button);
        if (mouseY >= top + 4 && mouseY < top + 22) {
            if (mouseX >= left + w - 22 && mouseX < left + w - 4) {
                mc.displayGuiScreen(null);
            } else if (mouseX >= left + 4 && mouseX < left + w - 24) {
                tab = mouseX < left + 4 + (w - 30) / 2 ? 0 : 1;
                click();
            }
            return;
        }
        int i = rowH > 0 ? Math.floorDiv(mouseY - (top + 28), rowH) : -1;
        if (mouseX >= left + 4 && mouseX < left + 4 + listW && i >= 0 && i < count()) {
            if (tab == 0) creature = i;
            else quest = i;
            click();
        }
    }

    private void click() {
        mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}
