package ru.smartpearl;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.EnderPearlItem;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public class SmartPearlManager {
    // Состояние процесса
    private static int delayTicks = 0;
    private static int pearlSlot = -1;
    private static int oldSlot = -1;
    private static float targetYaw = 0f;
    private static float targetPitch = 0f;

    // Флаги защиты
    private static boolean isProcessing = false;
    private static boolean pearlThrown = false;
    private static long lastThrowTime = 0;
    private static final int THROW_COOLDOWN_MS = 1000; // 1 секунда
    
    // Для плавного поворота
    private static float currentYaw = 0f;
    private static float currentPitch = 0f;
    private static final float ROTATION_SPEED = 15.0f; // Градусов за тик

    /**
     * Вызывается из SmartPearlMod при нажатии кнопки.
     */
    public static void triggerThrow() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        if (isProcessing || System.currentTimeMillis() - lastThrowTime < THROW_COOLDOWN_MS) {
            return;
        }

        // Очистка перед стартом
        resetProcess();

        if (!PearlTracker.hasValidTarget()) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] Нет цели!"), true);
            return;
        }

        int slot = findPearlSlot(mc);
        if (slot == -1) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] Нет перлов!"), true);
            return;
        }

        float[] angles = calculateThrowAngles(mc, PearlTracker.rememberedLandingSpot);

        pearlSlot = slot;
        oldSlot = mc.player.getInventory().getSelectedSlot();
        
        // Сохраняем текущие углы для плавного поворота
        currentYaw = mc.player.getYaw();
        currentPitch = mc.player.getPitch();
        
        targetYaw = angles[0];
        targetPitch = angles[1];

        // НЕ ПОВОРАЧИВАЕМ РЕЗКО! Просто запоминаем цель.
        // Поворот будет происходить плавно в onTick()

        if (oldSlot != pearlSlot) {
            mc.player.getInventory().setSelectedSlot(pearlSlot);
            if (mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(pearlSlot));
            }
        }

        isProcessing = true;
        pearlThrown = false;
        delayTicks = 5; // Увеличил время на плавный поворот (5 тиков)
        lastThrowTime = System.currentTimeMillis();
        
        mc.player.sendMessage(Text.literal("§a[SmartPearl] Прицеливание..."), true);
    }

    public static void onTick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || !isProcessing) {
            return;
        }

        delayTicks--;

        // ЭТАП ПЛАВНОГО ПОВОРОТА (пока delayTicks > 0)
        if (delayTicks > 0) {
            // Плавно приближаем текущие углы к целевым
            float yawDiff = targetYaw - currentYaw;
            float pitchDiff = targetPitch - currentPitch;
            
            // Нормализация углов (чтобы не крутился на 360)
            while (yawDiff > 180) yawDiff -= 360;
            while (yawDiff < -180) yawDiff += 360;

            if (Math.abs(yawDiff) > ROTATION_SPEED) {
                currentYaw += Math.signum(yawDiff) * ROTATION_SPEED;
            } else {
                currentYaw = targetYaw;
            }

            if (Math.abs(pitchDiff) > ROTATION_SPEED) {
                currentPitch += Math.signum(pitchDiff) * ROTATION_SPEED;
            } else {
                currentPitch = targetPitch;
            }

            // Применяем углы локально и отправляем пакет серверу
            mc.player.setYaw(currentYaw);
            mc.player.setPitch(currentPitch);
            
            if (mc.getNetworkHandler() != null) {
                // ИСПРАВЛЕНО: добавлен 4-й параметр changePosition = true
                mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
                    currentYaw, currentPitch, mc.player.isOnGround(), true
                ));
            }
            return; // Ждем следующего тика для продолжения поворота
        }

        // ЭТАП БРОСКА (когда поворот завершен)
        if (!pearlThrown) {
            ItemStack stack = mc.player.getMainHandStack();
            if (mc.player.getInventory().getSelectedSlot() == pearlSlot && 
                stack.getItem() instanceof EnderPearlItem && 
                mc.interactionManager != null) {
                
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                mc.player.swingHand(Hand.MAIN_HAND);
                pearlThrown = true;
                
                // === КРИТИЧЕСКИЙ ФИКС: Очищаем цель после броска ===
                PearlTracker.clearTarget();
                
                mc.player.sendMessage(Text.literal("§a[SmartPearl] Перл брошен!"), true);
            } else {
                forceReset();
                return;
            }
            delayTicks = 2; // Короткая пауза перед возвратом
        } else if (delayTicks <= 0) {
            // ВОЗВРАТ СЛОТА
            if (oldSlot != -1 && oldSlot != pearlSlot) {
                mc.player.getInventory().setSelectedSlot(oldSlot);
                if (mc.getNetworkHandler() != null) {
                    mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(oldSlot));
                }
            }
            forceReset();
        }
    }

    private static void resetProcess() {
        isProcessing = false;
        pearlThrown = false;
        delayTicks = 0;
        pearlSlot = -1;
        oldSlot = -1;
        // Не сбрасываем currentYaw/Pitch, чтобы не дергать камеру
    }

    private static void forceReset() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null && oldSlot != -1 && oldSlot != pearlSlot) {
            mc.player.getInventory().setSelectedSlot(oldSlot);
            if (mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(oldSlot));
            }
        }
        resetProcess();
    }

    public static boolean isBusy() {
        return isProcessing;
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
