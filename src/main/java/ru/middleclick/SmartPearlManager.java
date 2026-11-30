package ru.middleclick;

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
        if (throwStage > 0) return; // Уже кидаем
        if (!PearlTracker.hasValidTarget()) return; // Нет запомненной точки

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        int slot = findPearlSlot(mc);
        if (slot == -1) return; // Нет перлов

        // Считаем углы до запомненной точки
        float[] angles = calculateThrowAngles(mc, PearlTracker.rememberedLandingSpot);
        
        pearlSlot = slot;
        oldSlot = mc.player.getInventory().getSelectedSlot();
        targetYaw = angles[0];
        targetPitch = angles[1];
        
        throwStage = 1; // Начинаем безопасный бросок
    }

    public static void onTick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || throwStage == 0) return;

        // Последовательность обхода Grim (разбиваем на тики)
        switch (throwStage) {
            case 1:
                // Тик 1: Меняем слот и плавно поворачиваемся
                mc.player.getInventory().setSelectedSlot(pearlSlot);
                mc.player.setYaw(targetYaw);
                mc.player.setPitch(targetPitch);
                throwStage = 2;
                break;
            case 2:
                // Тик 2: Кидаем перл
                ItemStack stack = mc.player.getMainHandStack();
                if (stack.getItem() instanceof EnderPearlItem) {
                    mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                    mc.player.swingHand(Hand.MAIN_HAND);
                }
                throwStage = 3;
                break;
            case 3:
                // Тик 3: Возвращаем слот
                mc.player.getInventory().setSelectedSlot(oldSlot);
                throwStage = 0; // Сброс
                break;
        }
    }

    private static int findPearlSlot(MinecraftClient mc) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() instanceof EnderPearlItem) {
                return i;
            }
        }
        return -1;
    }

    private static float[] calculateThrowAngles(MinecraftClient mc, Vec3d targetPos) {
        Vec3d eyePos = mc.player.getEyePos();
        double dx = targetPos.x - eyePos.x;
        double dz = targetPos.z - eyePos.z;
        double dy = targetPos.y - eyePos.y;
        double distXZ = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0F);
        float directPitch = (float) -Math.toDegrees(Math.atan2(dy, distXZ));
        float bestPitch = directPitch;
        double minDiff = Double.MAX_VALUE;

        // Подбор идеального угла
        for (float pitch = directPitch; pitch >= -85.0f && pitch >= directPitch - 50.0f; pitch -= 0.5f) {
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
