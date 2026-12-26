package com.azure.pathogenesis.entity.ai.common;

import com.azure.pathogenesis.entity.PathogenMob;
import mod.azure.ovomorphosis.ai.crawl.SurfaceRouteStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class SurfaceDestinations {

    private static final int ATTEMPTS = 8;

    private static final double MIN_DISTANCE_SQR = 9.0D;

    private SurfaceDestinations() {}

    public static boolean canClimb(Mob agent) {
        return agent instanceof PathogenMob<?, ?> mob && mob.canClimbSurfaces();
    }

    @Nullable
    public static Vec3 random(PathfinderMob agent, int range, int verticalRange) {
        if (canClimb(agent)) {
            for (var attempt = 0; attempt < ATTEMPTS; attempt++) {
                var surface = findSurface(agent, range);

                if (surface != null) {
                    return surface;
                }
            }
        }

        return DefaultRandomPos.getPos(agent, range, verticalRange);
    }

    @Nullable
    public static Vec3 away(PathfinderMob agent, int range, int verticalRange, Vec3 threat) {
        var best = DefaultRandomPos.getPosAway(agent, range, verticalRange, threat);

        if (!canClimb(agent)) {
            return best;
        }

        var bestDistance = best == null ? agent.position().distanceToSqr(threat) : best.distanceToSqr(threat);

        for (var attempt = 0; attempt < ATTEMPTS; attempt++) {
            var surface = findSurface(agent, range);

            if (surface != null && surface.distanceToSqr(threat) > bestDistance) {
                best = surface;
                bestDistance = surface.distanceToSqr(threat);
            }
        }

        return best;
    }

    public static SurfaceRouteStyle randomStyle(RandomSource random) {
        return switch (random.nextInt(3)) {
            case 0 -> SurfaceRouteStyle.WALL;
            case 1 -> SurfaceRouteStyle.CEILING;
            default -> SurfaceRouteStyle.FLOOR;
        };
    }

    public static List<BlockPos> directRoute(Mob agent, BlockPos start, BlockPos goal, int maxRange, int goalRadius) {
        return List.of(goal);
    }

    @Nullable
    private static Vec3 findSurface(PathfinderMob agent, int range) {
        var random = agent.getRandom();
        var direction = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.6D, random.nextGaussian());

        if (direction.lengthSqr() < 0.01D) {
            return null;
        }

        var from = agent.getBoundingBox().getCenter();
        var hit = agent.level()
            .clip(
                new ClipContext(
                    from,
                    from.add(direction.normalize().scale(range)),
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    agent
                )
            );

        if (hit.getType() != HitResult.Type.BLOCK || hit.isInside()) {
            return null;
        }

        var surface = hit.getBlockPos().relative(hit.getDirection());
        return surface.distToCenterSqr(from) > MIN_DISTANCE_SQR ? Vec3.atBottomCenterOf(surface) : null;
    }
}
