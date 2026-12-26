package com.azure.pathogenesis.entity.ai.common;

import com.azure.pathogenesis.entity.PathogenMob;
import mod.azure.ovomorphosis.ai.crawl.SurfaceRouteStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class SurfacePathNavigation extends GroundPathNavigation {

    private static final double ARRIVAL_RADIUS = 1.0D;

    private static final double CONTACT_DISTANCE = 0.4D;

    private final PathogenMob<?, ?> climber;

    @Nullable
    private BlockPos destination;

    @Nullable
    private Entity pursued;

    @Nullable
    private SurfaceRouteStyle style;

    private double modifier = 1.0D;

    public SurfacePathNavigation(PathogenMob<?, ?> climber, Level level) {
        super(climber, level);
        this.climber = climber;
    }

    @Override
    public boolean moveTo(double x, double y, double z, double speed) {
        return moveTo(BlockPos.containing(x, y, z), speed, null);
    }

    @Override
    public boolean moveTo(Entity entity, double speed) {
        return moveTo(entity, speed, null);
    }

    @Override
    public boolean moveTo(@Nullable Path path, double speed) {
        return path != null && moveTo(path.getTarget(), speed, null);
    }

    public boolean moveTo(BlockPos position, double speed, @Nullable SurfaceRouteStyle routeStyle) {
        destination = position.immutable();
        pursued = null;
        style = routeStyle;
        modifier = speed;
        return true;
    }

    public boolean moveTo(Entity entity, double speed, @Nullable SurfaceRouteStyle routeStyle) {
        moveTo(entity.blockPosition(), speed, routeStyle);
        pursued = entity;
        return true;
    }

    @Override
    public boolean isDone() {
        return destination == null;
    }

    @Override
    public void stop() {
        clearDestination();
        var navigator = climber.getSurfaceNavigator();

        if (navigator != null) {
            navigator.stop();
        }
    }

    @Override
    public void tick() {}

    public void drive() {
        var navigator = climber.getSurfaceNavigator();

        if (destination == null || navigator == null) {
            return;
        }

        if (pursued != null) {
            if (!pursued.isAlive()) {
                stop();
                return;
            }

            destination = pursued.blockPosition();
        }

        var speed = climber.travelSpeed(modifier);
        var radius = pursued != null && climber.isClinging() ? 0.0D : ARRIVAL_RADIUS;

        switch (navigator.moveTo(destination, radius, speed, style)) {
            case MOVING -> {}
            case ARRIVED -> {
                if (pursued == null) {
                    clearDestination();
                } else {
                    closeIn(pursued, speed);
                }
            }
            case UNREACHABLE, STUCK -> clearDestination();
        }
    }

    private void clearDestination() {
        destination = null;
        pursued = null;
        style = null;
    }

    private void closeIn(Entity target, double speed) {
        climber.faceTarget(target);

        if (climber.isClinging() || !climber.onGround()) {
            return;
        }

        var offset = target.position().subtract(climber.position());
        var horizontal = new Vec3(offset.x, 0.0D, offset.z);
        var distance = horizontal.length();

        if (distance > CONTACT_DISTANCE) {
            var step = horizontal.scale(Math.min(speed, distance - CONTACT_DISTANCE) / distance);
            climber.setDeltaMovement(step.x, climber.getDeltaMovement().y, step.z);
            climber.hasImpulse = true;
        }
    }
}
