package ru.middleclick;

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
    
    // Память: где приземлится вражеский перл и когда мы это узнали
    public static Vec3d rememberedLandingSpot = null;
    public static long lastTrackedTime = 0;
    private static final long MEMORY_DURATION_MS = 3000; // Помним точку 3 секунды

    public static void onTick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;

        // Если прошло больше 3 секунд, забываем точку
        if (System.currentTimeMillis() - lastTrackedTime > MEMORY_DURATION_MS) {
            rememberedLandingSpot = null;
        }

        for (Entity entity : mc.world.getEntities()) {
            if (entity instanceof EnderPearlEntity pearl) {
                UUID pearlId = pearl.getUuid();
                if (seenPearls.contains(pearlId)) continue;
                if (pearl.age > 2) continue; // Смотрим только свежие перлы

                Entity owner = pearl.getOwner();
                // Если перл вражеский и он рядом (в радиусе 50 блоков)
                if (owner instanceof PlayerEntity player && player != mc.player && mc.player.distanceTo(player) < 50.0f) {
                    
                    // Вычисляем точку приземления
                    Vec3d predicted = predictPearlLanding(mc, pearl);
                    
                    // Запоминаем её!
                    rememberedLandingSpot = predicted;
                    lastTrackedTime = System.currentTimeMillis();
                    seenPearls.add(pearlId);
                }
            }
        }
        
        // Чистим память от старых перлов
        if (seenPearls.size() > 100) seenPearls.clear();
    }

    public static boolean hasValidTarget() {
        return rememberedLandingSpot != null && (System.currentTimeMillis() - lastTrackedTime <= MEMORY_DURATION_MS);
    }

    private static Vec3d predictPearlLanding(MinecraftClient mc, EnderPearlEntity pearl) {
        // ИСПРАВЛЕНИЕ: В 1.21.11 метод называется getEntityPos()
        Vec3d pos = pearl.getEntityPos(); 
        Vec3d vel = pearl.getVelocity();
        
        // Симуляция полета перла
        for (int i = 0; i < 200; i++) {
            Vec3d nextPos = pos.add(vel);
            
            // Обновленный конструктор рейкаста для 1.21.11
            HitResult hit = mc.world.raycast(new RaycastContext(
                    pos, nextPos,
                    RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE,
                    pearl
            ));
            
            if (hit.getType() != HitResult.Type.MISS) {
                return hit.getPos(); // Перл во что-то врезался
            }
            pos = nextPos;
            // Физика перла: сопротивление 0.99, гравитация 0.03
            vel = new Vec3d(vel.x * 0.99, vel.y * 0.99 - 0.03, vel.z * 0.99);
        }
        return pos;
    }
}
