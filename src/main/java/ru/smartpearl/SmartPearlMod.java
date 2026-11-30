package ru.smartpearl;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyMapping; // Изменено с KeyBinding
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class SmartPearlMod implements ClientModInitializer {
    public static KeyMapping smartPearlKey; // Изменено с KeyBinding

    @Override
    public void onInitializeClient() {
        // Регистрируем категорию через KeyMapping.Category.register
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.of("smartpearl", "main")
        );

        smartPearlKey = KeyBindingHelper.registerKeyBinding(new KeyMapping( // Изменено с KeyBinding
                "key.smartpearl.smartpearl",
                InputUtil.Type.MOUSE,
                GLFW.GLFW_MOUSE_BUTTON_4,
                category
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            PearlTracker.onTick(client);
            SmartPearlManager.onTick();
            while (smartPearlKey.wasPressed()) {
                SmartPearlManager.triggerThrow();
            }
        });
    }
}
