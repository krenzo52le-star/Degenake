package com.degenake.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

/** Three ways in: the button above the inventory, the I key and /index. */
public class IndexClient {
    private static final int BUTTON = 7666;
    private final KeyBinding key = new KeyBinding("degenake.index.key", Keyboard.KEY_I, "Degenake");
    private boolean wanted;

    void register() {
        ClientRegistry.registerKeyBinding(key);
        MinecraftForge.EVENT_BUS.register(this);
        ClientCommandHandler.instance.registerCommand(new Command());
    }

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent e) {
        if (key.isPressed()) Minecraft.getMinecraft().displayGuiScreen(new GuiIndex());
    }

    @SubscribeEvent
    public void onInit(GuiScreenEvent.InitGuiEvent.Post e) {
        if (e.getGui() instanceof GuiInventory || e.getGui() instanceof GuiContainerCreative) {
            e.getButtonList().add(new GuiButton(BUTTON, e.getGui().width / 2 - 30, 2, 60, 20,
                    I18n.format("degenake.index")));
        }
    }

    @SubscribeEvent
    public void onButton(GuiScreenEvent.ActionPerformedEvent.Post e) {
        if (e.getButton().id == BUTTON
                && (e.getGui() instanceof GuiInventory || e.getGui() instanceof GuiContainerCreative)) {
            Minecraft.getMinecraft().displayGuiScreen(new GuiIndex());
        }
    }

    // the chat closes itself after a command, so the screen has to wait a tick
    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase == TickEvent.Phase.END && wanted && Minecraft.getMinecraft().currentScreen == null) {
            wanted = false;
            Minecraft.getMinecraft().displayGuiScreen(new GuiIndex());
        }
    }

    private final class Command extends CommandBase {
        @Override
        public String getName() {
            return "index";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/index";
        }

        @Override
        public int getRequiredPermissionLevel() {
            return 0;
        }

        @Override
        public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
            return true;
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
            wanted = true;
        }
    }
}
