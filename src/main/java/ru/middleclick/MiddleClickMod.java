package ru.middleclick;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class MiddleClickMod implements ClientModInitializer {
    public static KeyBinding smartPearlKey;

    @Override
    public void onInitializeClient() {
        // Категория для настроек
        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("middleclick", "main"));

        // Наша новая кнопка для умного перла (по умолчанию Mouse 4 - боковая кнопка)
        smartPearlKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.middleclick.smartpearl", InputUtil.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_4, category
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;

            // Следим за вражескими перлами
            PearlTracker.onTick(client);
            
            // Обрабатываем наш бросок
            SmartPearlManager.onTick();

            // Если нажали кнопку
            while (smartPearlKey.wasPressed()) {
                SmartPearlManager.triggerThrow();
            }
        });
    }
}
