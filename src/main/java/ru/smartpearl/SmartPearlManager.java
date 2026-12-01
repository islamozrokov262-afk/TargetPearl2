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
    private static final int THROW_COOLDOWN_MS = 1000; // Оптимизированный кулдаун (1 сек)
    
    // Дополнительная защита от рассинхрона
    private static long processStartTime = 0;
    private static final int MAX_PROCESS_TIME_MS = 3000; // Максимальное время процесса

    /**
     * Вызывается из SmartPearlMod при нажатии кнопки.
     */
    public static void triggerThrow() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        // Жесткая проверка: если процесс идет или недавно был - игнорируем
        if (isProcessing || System.currentTimeMillis() - lastThrowTime < THROW_COOLDOWN_MS) {
            return;
        }

        // === ГЛАВНЫЙ ФИКС: ПОЛНАЯ ОЧИСТКА ПЕРЕД СТАРТОМ ===
        // Мы принудительно сбрасываем ВСЕ переменные перед началом нового цикла.
        // Это убирает любые "хвосты" от предыдущего броска, которые кикали на второй раз.
        resetAllVariables();

        // Проверка времени процесса (защита от зависаний, если вдруг что-то осталось)
        if (System.currentTimeMillis() - processStartTime > MAX_PROCESS_TIME_MS) {
            forceReset();
        }

        if (!PearlTracker.hasValidTarget()) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] Нет активной цели!"), true);
            return;
        }

        int slot = findPearlSlot(mc);
        if (slot == -1) {
            mc.player.sendMessage(Text.literal("§c[SmartPearl] Нет перлов в хотбаре!"), true);
            return;
        }

        float[] angles = calculateThrowAngles(mc, PearlTracker.rememberedLandingSpot);

        // Заполняем данные для нового цикла (они уже чистые благодаря resetAllVariables выше)
        pearlSlot = slot;
        oldSlot = mc.player.getInventory().getSelectedSlot();
        targetYaw = angles[0];
        targetPitch = angles[1];

        // Поворот
        mc.player.setYaw(targetYaw);
        mc.player.setPitch(targetPitch);
        
        // Смена слота
        if (oldSlot != pearlSlot) {
            mc.player.getInventory().setSelectedSlot(pearlSlot);
            if (mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(pearlSlot));
            }
        }

        isProcessing = true;
        pearlThrown = false;
        delayTicks = 2;
        lastThrowTime = System.currentTimeMillis();
        processStartTime = System.currentTimeMillis();
        
        mc.player.sendMessage(Text.literal("§a[SmartPearl] Бросок..."), true);
    }

    public static void onTick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || !isProcessing) {
            return;
        }

        // Защита от зависания процесса
        if (System.currentTimeMillis() - processStartTime > MAX_PROCESS_TIME_MS) {
            System.out.println("[SmartPearl] Таймаут процесса, принудительный сброс");
            forceReset();
            return;
        }

        delayTicks--;

        if (delayTicks == 0 && !pearlThrown) {
            // Бросок
            int currentSlot = mc.player.getInventory().getSelectedSlot();
            ItemStack stack = mc.player.getMainHandStack();
            
            // Проверка: точно ли у нас перл в руке и нужный слот?
            if (currentSlot == pearlSlot && stack.getItem() instanceof EnderPearlItem) {
                if (mc.interactionManager != null) {
                    mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                    mc.player.swingHand(Hand.MAIN_HAND);
                }
                pearlThrown = true;
                mc.player.sendMessage(Text.literal("§a[SmartPearl] Перл брошен!"), true);
            } else {
                // Если что-то пошло не так (слот сменился), прерываем безопасно
                System.out.println("[SmartPearl] Отмена: неверный слот или предмет");
                forceReset();
                return;
            }

            delayTicks = 4; // Увеличил задержку после броска для надежности
        } else if (delayTicks <= 0) {
            // Завершение
            forceReset();
        }
    }

    /**
     * Полный сброс всех переменных.
     * Вызывается ОБЯЗАТЕЛЬНО перед каждым новым triggerThrow() и в конце процесса.
     */
    private static void resetAllVariables() {
        isProcessing = false;
        pearlThrown = false;
        delayTicks = 0;
        pearlSlot = -1;
        oldSlot = -1;
        targetYaw = 0f;
        targetPitch = 0f;
        processStartTime = 0;
    }

    /**
     * Принудительный сброс с очисткой состояния.
     */
    private static void forceReset() {
        // Пытаемся вернуть слот, если процесс оборвался резко
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null && oldSlot != -1 && oldSlot != pearlSlot) {
            mc.player.getInventory().setSelectedSlot(oldSlot);
            if (mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(oldSlot));
            }
        }
        resetAllVariables();
    }

    public static boolean isBusy() {
        return isProcessing;
    }

    // --- Вспомогательные методы ---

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
