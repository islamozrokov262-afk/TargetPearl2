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

/**
 * Умный менеджер броска перлов с защитой от античитов (GrimAC).
 * Реализует конечный автомат для пошагового выполнения действий.
 */
public class SmartPearlManager {

    // --- Константы времени (в тиках) ---
    private static final int DELAY_PREPARE = 3;   // Пауза после смены слота перед броском (3 тика = ~150мс)
    private static final int DELAY_AFTER_THROW = 4; // Пауза после броска перед возвратом слота (4 тика = ~200мс)
    private static final long COOLDOWN_GLOBAL_MS = 1000; // Глобальный кулдаун между запусками (1 сек)

    // --- Состояние процесса ---
    private static int stage = 0;          // 0: Idle, 1: Prepare, 2: Throw, 3: Return
    private static int timer = 0;          // Таймер обратного отсчета для текущего этапа
    
    private static int targetPearlSlot = -1; // Слот, где лежит перл
    private static int previousSlot = -1;    // Слот, который был до начала
    private static float aimYaw = 0f;        // Целевой угол поворота
    private static float aimPitch = 0f;      // Целевой угол наклона

    // --- Флаги защиты ---
    private static boolean isBusy = false;   // Занят ли процессор выполнением действий
    private static long lastExecutionTime = 0; // Время последнего успешного запуска

    /**
     * Точка входа. Вызывается при нажатии кнопки.
     * Инициализирует процесс, если мы свободны.
     */
    public static void triggerThrow() {
        MinecraftClient mc = MinecraftClient.getInstance();
        
        // Базовые проверки
        if (mc.player == null || mc.currentScreen != null) return;
        if (isBusy) return; // Уже выполняем действие
        
        // Проверка глобального кулдауна
        long now = System.currentTimeMillis();
        if (now - lastExecutionTime < COOLDOWN_GLOBAL_MS) {
            return;
        }

        // Проверка цели
        if (!PearlTracker.hasValidTarget()) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] Нет активной цели!"), true);
            return;
        }

        // Поиск перла
        int slot = findPearlSlot(mc);
        if (slot == -1) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] Нет эндер-перлов в хотбаре!"), true);
            return;
        }

        // Расчет углов
        float[] angles = calculateThrowAngles(mc, PearlTracker.rememberedLandingSpot);

        // === КРИТИЧЕСКИЙ МОМЕНТ: ПОЛНАЯ ОЧИСТКА ПЕРЕД СТАРТОМ ===
        // Мы сбрасываем ВСЕ переменные в исходное состояние, чтобы не было "хвостов" от прошлого раза
        resetStateInternal();

        // Заполняем данные для нового цикла
        targetPearlSlot = slot;
        previousSlot = mc.player.getInventory().getSelectedSlot();
        aimYaw = angles[0];
        aimPitch = angles[1];

        // Начинаем выполнение
        isBusy = true;
        lastExecutionTime = now;
        
        // Переход на ЭТАП 1: Подготовка (Поворот + Смена слота)
        startStagePrepare(mc);
    }

    /**
     * Основной цикл обработки (вызывается каждый тик).
     */
    public static void onTick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || !isBusy) {
            return;
        }

        timer--;

        // Если таймер истек, переходим к следующему действию в зависимости от этапа
        if (timer <= 0) {
            switch (stage) {
                case 1: // Этап подготовки завершен -> БРОСОК
                    executeThrow(mc);
                    break;
                
                case 2: // Этап броска завершен -> ВОЗВРАТ СЛОТА
                    executeReturnSlot(mc);
                    break;

                case 3: // Этап возврата завершен -> ЗАВЕРШЕНИЕ
                    finishProcess();
                    break;
            }
        }
    }

    // --- Логика этапов ---

    private static void startStagePrepare(MinecraftClient mc) {
        stage = 1;
        timer = DELAY_PREPARE;

        // Действия этапа: Поворот и смена слота
        mc.player.setYaw(aimYaw);
        mc.player.setPitch(aimPitch);

        if (previousSlot != targetPearlSlot) {
            mc.player.getInventory().setSelectedSlot(targetPearlSlot);
            if (mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(targetPearlSlot));
            }
        }
        
        mc.player.sendMessage(Text.literal("§7[SmartPearl] Прицеливание..."), true);
    }

    private static void executeThrow(MinecraftClient mc) {
        stage = 2;
        timer = DELAY_AFTER_THROW;

        // Проверка: действительно ли у нас перл в руке?
        ItemStack stack = mc.player.getMainHandStack();
        int currentSlot = mc.player.getInventory().getSelectedSlot();

        if (currentSlot == targetPearlSlot && stack.getItem() instanceof EnderPearlItem) {
            if (mc.interactionManager != null) {
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                mc.player.swingHand(Hand.MAIN_HAND);
                mc.player.sendMessage(Text.literal("§a[SmartPearl] Бросок выполнен!"), true);
            }
        } else {
            // Если что-то пошло не так (слот сменился externally), прерываем безопасно
            System.out.println("[SmartPearl] Отмена броска: несоответствие слота или предмета.");
            finishProcess();
        }
    }

    private static void executeReturnSlot(MinecraftClient mc) {
        stage = 3;
        timer = 2; // Небольшая пауза перед финальным сбросом

        // Возвращаем старый слот, только если он отличается
        if (previousSlot != -1 && previousSlot != targetPearlSlot) {
            mc.player.getInventory().setSelectedSlot(previousSlot);
            if (mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(previousSlot));
            }
        }
    }

    private static void finishProcess() {
        // === КРИТИЧЕСКИЙ МОМЕНТ: ПОЛНАЯ ОЧИСТКА ПОСЛЕ ФИНИША ===
        resetStateInternal();
        isBusy = false; // Разрешаем новый запуск
    }

    /**
     * Внутренний метод полного сброса всех переменных.
     * Гарантирует отсутствие "хвостов" данных.
     */
    private static void resetStateInternal() {
        stage = 0;
        timer = 0;
        targetPearlSlot = -1;
        previousSlot = -1;
        aimYaw = 0f;
        aimPitch = 0f;
        // isBusy сбрасывается отдельно в finishProcess
    }

    public static boolean isBusy() {
        return isBusy;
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
