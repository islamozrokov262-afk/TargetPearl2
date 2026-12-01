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
    // Таймеры и состояние
    private static int actionTimer = 0;
    private static int currentStage = 0; // 0: Idle, 1: Prep, 2: Throw Wait, 3: Return Wait
    
    private static int pearlSlot = -1;
    private static int oldSlot = -1;
    private static float targetYaw = 0f;
    private static float targetPitch = 0f;
    
    // Защита
    private static boolean isLocked = false; // Блокировка повторных нажатий
    private static long lastActionTime = 0;
    private static final int COOLDOWN_MS = 1200; // 1.2 сек кулдаун

    public static void triggerThrow() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        // Жесткая блокировка: если занято или кулдаун не прошел
        if (isLocked || System.currentTimeMillis() - lastActionTime < COOLDOWN_MS) {
            return;
        }

        if (!PearlTracker.hasValidTarget()) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] Нет цели!"), true);
            return;
        }

        int slot = findPearlSlot(mc);
        if (slot == -1) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] Нет перлов!"), true);
            return;
        }

        // СБРОС ПЕРЕД СТАРТОМ (Критически важно!)
        resetState();

        float[] angles = calculateThrowAngles(mc, PearlTracker.rememberedLandingSpot);

        pearlSlot = slot;
        oldSlot = mc.player.getInventory().getSelectedSlot();
        targetYaw = angles[0];
        targetPitch = angles[1];

        // Этап 1: Подготовка (Поворот + Слот)
        mc.player.setYaw(targetYaw);
        mc.player.setPitch(targetPitch);
        
        if (oldSlot != pearlSlot) {
            mc.player.getInventory().setSelectedSlot(pearlSlot);
            if (mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(pearlSlot));
            }
        }

        isLocked = true;
        currentStage = 1;
        actionTimer = 5; // УВЕЛИЧЕНО: 5 тиков (~250мс) подготовки перед броском
        lastActionTime = System.currentTimeMillis();
        
        mc.player.sendMessage(Text.literal("§a[SmartPearl] Прицеливание..."), true);
    }

    public static void onTick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || !isLocked) return;

        actionTimer--;

        if (actionTimer <= 0) {
            switch (currentStage) {
                case 1:
                    // Этап 2: Бросок
                    ItemStack stack = mc.player.getMainHandStack();
                    // Проверка: точно ли у нас перл в руке?
                    if (stack.getItem() instanceof EnderPearlItem && mc.interactionManager != null) {
                        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                        mc.player.swingHand(Hand.MAIN_HAND);
                        mc.player.sendMessage(Text.literal("§a[SmartPearl] Бросок!"), true);
                    } else {
                        // Если перла нет (конфликт), прерываем безопасно
                        System.out.println("[SmartPearl] Отмена: нет перла в руке");
                        finishProcess();
                        return;
                    }
                    
                    currentStage = 2;
                    actionTimer = 4; // УВЕЛИЧЕНО: 4 тика ожидания перед возвратом слота
                    break;

                case 2:
                    // Этап 3: Возврат слота
                    if (oldSlot != -1 && oldSlot != pearlSlot) {
                        mc.player.getInventory().setSelectedSlot(oldSlot);
                        if (mc.getNetworkHandler() != null) {
                            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(oldSlot));
                        }
                    }
                    
                    // Завершение
                    finishProcess();
                    break;
            }
        }
    }

    // Полная очистка состояния
    private static void resetState() {
        currentStage = 0;
        actionTimer = 0;
        pearlSlot = -1;
        oldSlot = -1;
        // Углы не сбрасываем намеренно, чтобы не дергать камеру, но логика очищена
    }

    // Финализация процесса
    private static void finishProcess() {
        isLocked = false;
        currentStage = 0;
        actionTimer = 0;
        pearlSlot = -1;
        oldSlot = -1;
    }

    public static boolean isBusy() {
        return isLocked;
    }

    // --- Вспомогательные методы (без изменений) ---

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
