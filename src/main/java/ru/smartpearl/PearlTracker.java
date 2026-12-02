package ru.smartpearl;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class PearlTracker {
    private static final Set<UUID> seenPearls = new HashSet<>();
    public static Vec3d rememberedLandingSpot = null;
    public static long lastTrackedTime = 0;
    private static final long MEMORY_DURATION_MS = 5000; // 5 секунд

    public static void onTick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;
        
        // Очищаем старую цель, если она устарела (больше 5 сек)
        if (System.currentTimeMillis() - lastTrackedTime > MEMORY_DURATION_MS) {
            rememberedLandingSpot = null;
        }

        for (Entity entity : mc.world.getEntities()) {
            if (entity instanceof EnderPearlEntity pearl) {
                UUID pearlId = pearl.getUuid();
                
                // Пропускаем, если уже видели этот перл или он слишком старый (age > 20 тиков)
                if (seenPearls.contains(pearlId) || pearl.age > 20) continue;

                Entity owner = pearl.getOwner();
                
                // Проверяем, что это чужой перл
                // Условие: владелец не мы ИЛИ (владелец null ИЛИ владелец игрок на расстоянии > 5 блоков)
                if (owner != mc.player && (owner == null || (owner instanceof PlayerEntity && mc.player.distanceTo(owner) > 5.0f))) {
                    rememberedLandingSpot = predictPearlLanding(mc, pearl);
                    lastTrackedTime = System.currentTimeMillis();
                    seenPearls.add(pearlId);
                }
            }
        }

        if (seenPearls.size() > 100) seenPearls.clear();
    }

    public static boolean hasValidTarget() {
        return rememberedLandingSpot != null && (System.currentTimeMillis() - lastTrackedTime <= MEMORY_DURATION_MS);
    }

    // НОВЫЙ МЕТОД: Принудительная очистка цели (нужен для менеджера)
    public static void clearTarget() {
        rememberedLandingSpot = null;
        lastTrackedTime = 0;
    }

    private static Vec3d predictPearlLanding(MinecraftClient mc, EnderPearlEntity pearl) {
        // ИСПРАВЛЕНИЕ ДЛЯ 1.21.11: используем getX/Y/Z вместо getPos()
        Vec3d pos = new Vec3d(pearl.getX(), pearl.getY(), pearl.getZ());
        Vec3d vel = pearl.getVelocity();

        for (int i = 0; i < 200; i++) {
            Vec3d nextPos = pos.add(vel);
            HitResult hit = mc.world.raycast(new RaycastContext(
                pos, nextPos, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, pearl
            ));
            if (hit.getType() != HitResult.Type.MISS) return hit.getPos();
            pos = nextPos;
            // Физика падения перла
            vel = new Vec3d(vel.x * 0.99, vel.y * 0.99 - 0.03, vel.z * 0.99);
        }
        return pos;
    }
}
