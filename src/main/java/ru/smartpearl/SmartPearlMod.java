package ru.smartpearl;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyMapping; // В 1.21.11 это KeyMapping
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.InputConstants;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class SmartPearlMod implements ClientModInitializer {
    public static KeyMapping smartPearlKey; // Используем KeyMapping

    @Override
    public void onInitializeClient() {
        // Создаем и регистрируем категорию (официальный метод для 1.21.11)
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.of("smartpearl", "main")
        );

        // Регистрируем кнопку с типом MOUSE из InputConstants
        smartPearlKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.smartpearl.smartpearl",
                InputConstants.Type.MOUSE, // <-- ВАЖНО: InputConstants, а не InputUtil
                GLFW.GLFW_MOUSE_BUTTON_4,
                category
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            PearlTracker.onTick(client);
            SmartPearlManager.onTick();
            // В 1.21.11 метод для проверки нажатия называется wasPressed()
            while (smartPearlKey.wasPressed()) {
                SmartPearlManager.triggerThrow();
            }
        });
    }
}
