package com.microbattlealerts.alerts;

import org.lwjgl.input.Keyboard;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;
import net.weavemc.api.event.KeyboardEvent;
import net.weavemc.api.event.SubscribeEvent;

public class KeyHandler {
    // Default open key: P (LWJGL keycode 25), held together with Shift.
    private static final int OPEN_KEY = Keyboard.KEY_P;
    // F4 toggles the height limit plane.
    private static final int TOGGLE_LIMITS_KEY = Keyboard.KEY_F4;
    // F6 toggles the map-detection debug dump (sidebar + chat lines to chat).
    private static final int TOGGLE_DEBUG_KEY = Keyboard.KEY_F6;

    @SubscribeEvent
    public void onKey(KeyboardEvent event) {
        if (!event.getKeyState()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.currentScreen != null) {
            return;
        }
        int code = event.getKeyCode();
        if (code == OPEN_KEY) {
            boolean shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
            if (shift) {
                mc.displayGuiScreen(new GuiAlertSettings());
            }
        } else if (code == TOGGLE_LIMITS_KEY) {
            ModConfig.limitsEnabled = !ModConfig.limitsEnabled;
            ModConfig.save();
            msg("Height limit: " + (ModConfig.limitsEnabled ? "§aON" : "§cOFF"));
        } else if (code == TOGGLE_DEBUG_KEY) {
            ModConfig.debugDetect = !ModConfig.debugDetect;
            ModConfig.save();
            msg("Detect debug: " + (ModConfig.debugDetect ? "§aON" : "§cOFF"));
        }
    }

    private static void msg(String s) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new ChatComponentText("[MBA] " + s));
        }
    }
}
