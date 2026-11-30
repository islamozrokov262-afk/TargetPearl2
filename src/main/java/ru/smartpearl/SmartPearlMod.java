package ru.smartpearl;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding; // В Yarn это KeyBinding
import net.minecraft.client.util.InputUtil; // В Yarn это InputUtil
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class SmartPearlMod implements ClientModInitializer {
    public static KeyBinding smartPearlKey;

    @Override
    public void onInitializeClient() {
        // Создаем категорию через KeyBinding.Category.create()
        KeyBinding.Category category = KeyBinding.Category.create(
                Identifier.of("smartpearl", "main")
        );

        smartPearlKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.smartpearl.smartpearl",
                InputUtil.Type.MOUSE, // Используем InputUtil.Type.MOUSE
                GLFW.GLFW_MOUSE_BUTTON_4,
                category
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            PearlTracker.onTick(client);
            SmartPearlManager.onTick();
            // wasPressed() в Yarn работает
            while (smartPearlKey.wasPressed()) {
                SmartPearlManager.triggerThrow();
            }
        });
    }
}
