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
    private static final long MEMORY_DURATION_MS = 5000; // Увеличили до 5 секунд

    public static void onTick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;
        if (System.currentTimeMillis() - lastTrackedTime > MEMORY_DURATION_MS) {
            rememberedLandingSpot = null;
        }

        for (Entity entity : mc.world.getEntities()) {
            if (entity instanceof EnderPearlEntity pearl) {
                UUID pearlId = pearl.getUuid();
                // Увеличили порог age до 20 тиков (1 сек), чтобы не пропускать перлы из-за пинга
                if (seenPearls.contains(pearlId) || pearl.age > 20) continue;

                Entity owner = pearl.getOwner();
                // Проверяем чужой перл (или если owner == null на некоторых серверах)
                if (owner != mc.player && (owner == null || (owner instanceof PlayerEntity && mc.player.distanceTo(owner) < 60.0f))) {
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

    private static Vec3d predictPearlLanding(MinecraftClient mc, EnderPearlEntity pearl) {
        Vec3d pos = pearl.getEntityPos();
        Vec3d vel = pearl.getVelocity();

        for (int i = 0; i < 200; i++) {
            Vec3d nextPos = pos.add(vel);
            HitResult hit = mc.world.raycast(new RaycastContext(
                    pos, nextPos, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, pearl
            ));
            if (hit.getType() != HitResult.Type.MISS) return hit.getPos();
            pos = nextPos;
            vel = new Vec3d(vel.x * 0.99, vel.y * 0.99 - 0.03, vel.z * 0.99);
        }
        return pos;
    }
}
