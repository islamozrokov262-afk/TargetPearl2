package ru.smartpearl;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class SmartPearlMod implements ClientModInitializer {
    public static KeyBinding smartPearlKey;

    @Override
    public void onInitializeClient() {
        // Используем стандартную категорию MISC, которая точно существует
        smartPearlKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.smartpearl.smartpearl",
                InputUtil.Type.MOUSE,
                GLFW.GLFW_MOUSE_BUTTON_4,
                KeyBinding.Category.MISC // <-- ИСПОЛЬЗУЕМ СТАНДАРТНУЮ КАТЕГОРИЮ
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            PearlTracker.onTick(client);
            SmartPearlManager.onTick();
            
            // В 1.21.11 правильнее использовать consumeClick() для обработки нажатий
            while (smartPearlKey.consumeClick()) {
                SmartPearlManager.triggerThrow();
            }
        });
    }
}
