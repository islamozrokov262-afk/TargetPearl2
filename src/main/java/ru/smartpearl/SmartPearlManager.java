package ru.smartpearl;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.EnderPearlItem;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.text.Text;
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
    
    // Для защиты от GrimAC
    private static long lastActionTime = 0;
    private static final int ACTION_COOLDOWN = 100; // 100мс между действиями

    public static void triggerThrow() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        // Проверка кулдауна для GrimAC
        if (System.currentTimeMillis() - lastActionTime < ACTION_COOLDOWN) return;
        
        if (throwStage > 0) return;

        if (!PearlTracker.hasValidTarget()) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] Нет активного вражеского перла!"), true);
            return;
        }

        int slot = findPearlSlot(mc);
        if (slot == -1) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] В хотбаре нет эндер-перлов!"), true);
            return;
        }

        float[] angles = calculateThrowAngles(mc, PearlTracker.rememberedLandingSpot);

        pearlSlot = slot;
        oldSlot = mc.player.getInventory().getSelectedSlot();
        targetYaw = angles[0];
        targetPitch = angles[1];

        throwStage = 1;
        lastActionTime = System.currentTimeMillis(); // Обновляем время последнего действия
        mc.player.sendMessage(Text.literal("§a[SmartPearl] Кидаю перл в цель!"), true);
    }

    public static void onTick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || throwStage == 0) return;

        switch (throwStage) {
            case 1:
                // Плавная смена слота
                mc.player.getInventory().setSelectedSlot(pearlSlot);
                if (mc.getNetworkHandler() != null) {
                    mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(pearlSlot));
                }
                
                // ПЛАВНОЕ изменение углов вместо мгновенного (для GrimAC)
                float currentYaw = mc.player.getYaw();
                float currentPitch = mc.player.getPitch();
                
                // Интерполяция для плавности
                mc.player.setYaw(currentYaw + (targetYaw - currentYaw) * 0.5f);
                mc.player.setPitch(currentPitch + (targetPitch - currentPitch) * 0.5f);
                
                // Проверяем, достигли ли целевых углов (допуск 1 градус)
                if (Math.abs(mc.player.getYaw() - targetYaw) < 1.0f && 
                    Math.abs(mc.player.getPitch() - targetPitch) < 1.0f) {
                    throwStage = 2;
                }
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
                // Возврат старого слота
                mc.player.getInventory().setSelectedSlot(oldSlot);
                if (mc.getNetworkHandler() != null) {
                    mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(oldSlot));
                }
                throwStage = 0;
                break;
        }
    }

    private static int findPearlSlot(MinecraftClient mc) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() instanceof EnderPearlItem) return i;
        }
        return -1;
    }

    private static float[] calculateThrowAngles(MinecraftClient mc, Vec3d targetPos) {
        Vec3d eyePos = mc.player.getEyePos();
        double dx = targetPos.x - eyePos.x;
        double dz = targetPos.z - eyePos.z;
        double dy = targetPos.y - eyePos.y;
        double distXZ = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0f);
        float directPitch = (float) -Math.toDegrees(Math.atan2(dy, distXZ));
        float bestPitch = directPitch;
        double minDiff = Double.MAX_VALUE;

        for (float pitch = Math.min(85.0f, directPitch + 10.0f); pitch >= -85.0f && pitch >= directPitch - 60.0f; pitch -= 1.0f) {
            Vec3d land = simulatePlayerThrow(mc, eyePos, yaw, pitch);
            double dist = land.distanceTo(targetPos);
            if (dist < minDiff) {
                minDiff = dist;
                bestPitch = pitch;
            }
        }

        return new float[]{yaw, bestPitch};
    }

    private static Vec3d simulatePlayerThrow(MinecraftClient mc, Vec3d eyePos, float yaw, float pitch) {
        double f = 1.5;
        double vx = -Math.sin(Math.toRadians(yaw)) * Math.cos(Math.toRadians(pitch)) * f;
        double vy = -Math.sin(Math.toRadians(pitch)) * f;
        double vz = Math.cos(Math.toRadians(yaw)) * Math.cos(Math.toRadians(pitch)) * f;

        Vec3d vel = new Vec3d(vx, vy, vz);
        Vec3d pos = eyePos;

        for (int i = 0; i < 200; i++) {
            Vec3d nextPos = pos.add(vel);
            HitResult hit = mc.world.raycast(new RaycastContext(
                pos, nextPos, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player
            ));
            if (hit.getType() != HitResult.Type.MISS) return hit.getPos();
            pos = nextPos;
            vel = new Vec3d(vel.x * 0.99, vel.y * 0.99 - 0.03, vel.z * 0.99);
        }
        return pos;
    }
}
