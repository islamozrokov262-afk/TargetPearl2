package ru.smartpearl;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.EnderPearlItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public class SmartPearlManager {
    private static int throwStage = 0;
    private static int pearlSlot = -1;
    private static int oldSlot = -1;
    private static float targetYaw = 0f;
    private static float targetPitch = 0f;

    public static void triggerThrow() {
        if (throwStage > 0 || !PearlTracker.hasValidTarget()) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        int slot = findPearlSlot(mc);
        if (slot == -1) return;

        float[] angles = calculateThrowAngles(mc, PearlTracker.rememberedLandingSpot);
        
        pearlSlot = slot;
        oldSlot = mc.player.getInventory().getSelectedSlot();
        targetYaw = angles[0];
        targetPitch = angles[1];
        
        throwStage = 1;
    }

    public static void onTick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || throwStage == 0) return;

        switch (throwStage) {
            case 1:
                // Просто меняем слот через штатный метод — клиент сам отправит пакет
                mc.player.getInventory().setSelectedSlot(pearlSlot); 
                mc.player.setYaw(targetYaw);
                mc.player.setPitch(targetPitch);
                throwStage = 2;
                break;
            case 2:
                ItemStack stack = mc.player.getMainHandStack();
                if (stack.getItem() instanceof EnderPearlItem && mc.interactionManager != null) {
                    mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                    mc.player.swingHand(Hand.MAIN_HAND);
                }
                throwStage = 3;
                break;
            case 3:
                // Возвращаем старый слот
                mc.player.getInventory().setSelectedSlot(oldSlot); 
                throwStage = 0;
                break;
        }
    }

    // ... остальные методы (findPearlSlot, calculateThrowAngles, simulatePlayerThrow) оставляем без изменений
}
