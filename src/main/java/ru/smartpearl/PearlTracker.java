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
    
    // Здесь хранится точка, куда приземлится перл
    public static Vec3d rememberedLandingSpot = null;
    public static long lastTrackedTime = 0;
    
    // Помним точку 5 секунд (5000 мс), как вы и делали с Quen
    private static final long MEMORY_DURATION_MS = 5000; 

    public static void onTick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;

        // Если прошло больше 5 секунд, забываем точку
        if (System.currentTimeMillis() - lastTrackedTime > MEMORY_DURATION_MS) {
            rememberedLandingSpot = null;
        }

        for (Entity entity : mc.world.getEntities()) {
            if (entity instanceof EnderPearlEntity pearl) {
                UUID pearlId = pearl.getUuid();
                
                // Игнорируем уже увиденные перлы и старые (если перл летит больше 1 сек, он уже не так важен)
                if (seenPearls.contains(pearlId) || pearl.age > 20) continue;

                Entity owner = pearl.getOwner();
                
                // Проверка: перл не наш, и владелец находится в радиусе 50 блоков.
                // Добавлена проверка owner == null на случай багов с некоторыми серверами.
                if (owner != mc.player && (owner == null || (owner instanceof PlayerEntity && mc.player.distanceTo(owner) < 50.0f))) {
                    
                    // Вычисляем точку приземления
                    rememberedLandingSpot = predictPearlLanding(mc, pearl);
                    lastTrackedTime = System.currentTimeMillis();
                    seenPearls.add(pearlId);
                }
            }
        }
        
        // Чистим память, чтобы не забивалась
        if (seenPearls.size() > 100) seenPearls.clear();
    }

    public static boolean hasValidTarget() {
        return rememberedLandingSpot != null && (System.currentTimeMillis() - lastTrackedTime <= MEMORY_DURATION_MS);
    }

    private static Vec3d predictPearlLanding(MinecraftClient mc, EnderPearlEntity pearl) {
        Vec3d pos = pearl.getEntityPos(); 
        Vec3d vel = pearl.getVelocity();
        
        // Симуляция полета перла (до 200 тиков)
        for (int i = 0; i < 200; i++) {
            Vec3d nextPos = pos.add(vel);
            
            HitResult hit = mc.world.raycast(new RaycastContext(
                    pos, nextPos, 
                    RaycastContext.ShapeType.COLLIDER, 
                    RaycastContext.FluidHandling.NONE, 
                    pearl
            ));
            
            // Если перл во что-то врезался (блок или земля)
            if (hit.getType() != HitResult.Type.MISS) {
                return hit.getPos();
            }
            
            pos = nextPos;
            // Физика перла: сопротивление воздуха 0.99 и гравитация 0.03
            vel = new Vec3d(vel.x * 0.99, vel.y * 0.99 - 0.03, vel.z * 0.99);
        }
        
        // Если он никуда не врезался за 200 тиков, возвращаем последнюю точку
        return pos;
    }
}
