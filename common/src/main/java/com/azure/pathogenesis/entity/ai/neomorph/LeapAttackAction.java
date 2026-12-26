package com.azure.pathogenesis.entity.ai.neomorph;

import com.azure.azurecortex.api.action.Action;
import com.azure.azurecortex.api.action.ActionOutcome;
import com.azure.azurecortex.api.action.ActionStatus;
import com.azure.azurecortex.api.blackboard.Blackboard;
import com.azure.azurecortex.api.blackboard.CommonBlackboardKeys;
import com.azure.azurecortex.goap.PlanFailureReason;
import com.azure.azurecortex.runtime.CooldownTracker;
import com.azure.azurecortex.runtime.InterruptCategory;
import com.azure.pathogenesis.Pathogenesis;
import com.azure.pathogenesis.entity.NeomorphEntity;
import com.azure.pathogenesis.entity.ai.common.PathogenBlackboardKeys;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public class LeapAttackAction implements Action<NeomorphEntity, NeomorphGoal> {

    private static final int LAUNCH_TICK = 8;

    private static final int GRAB_DELAY = 4;

    private static final int MIN_FLIGHT_TICKS = 4;

    private static final int MAX_FLIGHT_TICKS = 14;

    private static final double AIR_FRICTION = 0.91D;

    private static final double VERTICAL_DRAG = 0.98D;

    private final int priority;

    private int ticks;

    private boolean launched;

    private boolean hit;

    public LeapAttackAction(int priority) {
        this.priority = priority;
    }

    @Override
    public void start(NeomorphEntity agent, Blackboard blackboard, CooldownTracker cooldowns) {
        ticks = 0;
        launched = false;
        hit = false;
        agent.getNavigation().stop();
        agent.onLeapWindup();
    }

    @Override
    public ActionOutcome<NeomorphGoal> tick(NeomorphEntity agent, Blackboard blackboard, CooldownTracker cooldowns) {
        var target = blackboard.get(CommonBlackboardKeys.TARGET);
        ticks++;
        if (!launched) {
            if (target == null || !target.isAlive()) {
                return ActionOutcome.failed(PlanFailureReason.FAILED_TARGET_LOST, agent.blockPosition());
            }
            agent.getLookControl().setLookAt(target, 90.0F, 90.0F);
            agent.faceTarget(target);
            if (ticks < LAUNCH_TICK) {
                return ActionOutcome.running();
            }
            var fromSurface = agent.isClinging();
            var navigator = agent.getSurfaceNavigator();
            if (navigator != null) {
                navigator.release();
            }
            agent.setDeltaMovement(fromSurface ? surfaceLeap(agent, target) : groundLeap(agent, target));
            agent.hasImpulse = true;
            agent.onLeapLaunch();
            launched = true;
            return ActionOutcome.running();
        }
        if (
            !hit && target != null && target.isAlive() && agent.getBoundingBox()
                .inflate(0.4D)
                .intersects(target.getBoundingBox())
        ) {
            hit = true;
            agent.doHurtTarget(target);
        }
        if (agent.onGround() && ticks > 12 || ticks > 38 || hasGrabbedSurface(agent)) {
            return ActionOutcome.success();
        }
        return ActionOutcome.running();
    }

    private static Vec3 groundLeap(NeomorphEntity agent, LivingEntity target) {
        var delta = target.position().subtract(agent.position());
        var horizontal = new Vec3(delta.x, 0.0D, delta.z);
        var distance = horizontal.length();
        return horizontal.normalize()
            .scale(Math.min(1.6D, 0.35D + distance * 0.16D))
            .add(0.0D, 0.42D + Math.max(0.0D, delta.y) * 0.08D, 0.0D);
    }

    private static Vec3 surfaceLeap(NeomorphEntity agent, LivingEntity target) {
        var offset = target.position().subtract(agent.position());
        var flight = Mth.clamp(Mth.ceil(offset.length() * 1.5D), MIN_FLIGHT_TICKS, MAX_FLIGHT_TICKS);
        var horizontalReach = 0.0D;
        var verticalReach = 0.0D;
        var drop = 0.0D;
        var horizontalSpeed = 1.0D;
        var verticalSpeed = 1.0D;
        var fallSpeed = 0.0D;
        for (var tick = 0; tick < flight; tick++) {
            horizontalReach += horizontalSpeed;
            verticalReach += verticalSpeed;
            drop += fallSpeed;
            horizontalSpeed *= AIR_FRICTION;
            verticalSpeed *= VERTICAL_DRAG;
            fallSpeed = (fallSpeed + agent.getGravity()) * VERTICAL_DRAG;
        }
        return new Vec3(offset.x / horizontalReach, (offset.y + drop) / verticalReach, offset.z / horizontalReach);
    }

    private boolean hasGrabbedSurface(NeomorphEntity agent) {
        if (
            ticks < LAUNCH_TICK + GRAB_DELAY || agent.onGround()
                || !agent.horizontalCollision && !agent.verticalCollision
        ) {
            return false;
        }
        var navigator = agent.getSurfaceNavigator();
        return navigator != null && navigator.grabSurface();
    }

    @Override
    public void stop(NeomorphEntity agent, Blackboard blackboard, CooldownTracker cooldowns, ActionStatus reason) {
        cooldowns.set(
            PathogenBlackboardKeys.COOLDOWN,
            Pathogenesis.getConfig().entityConfigs.neomorphConfigs.neomorphLeapCooldown
        );
    }

    @Override
    public boolean isInterruptible() {
        return false;
    }

    @Override
    public InterruptCategory interruptCategory() {
        return InterruptCategory.LOCKED;
    }

    @Override
    public int priority() {
        return priority;
    }

    @Override
    public String debugName() {
        return "neomorph_leap";
    }
}
