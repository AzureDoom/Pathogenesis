package com.azure.pathogenesis.entity.ai.common;

import com.azure.azurecortex.api.action.ActionOutcome;
import com.azure.azurecortex.api.blackboard.Blackboard;
import com.azure.azurecortex.api.blackboard.CommonBlackboardKeys;
import com.azure.azurecortex.goap.PlanFailureReason;
import com.azure.azurecortex.runtime.CooldownTracker;
import com.azure.azurecortex.runtime.InterruptCategory;
import com.azure.pathogenesis.entity.PathogenMob;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;

import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

public class WindupMeleeAction<E extends PathfinderMob, G> extends PathogenAction<E, G> {

    @FunctionalInterface
    public interface Contact<E> {

        boolean test(E agent, LivingEntity target, BooleanSupplier fallback);
    }

    private final IntSupplier windup;

    private final double reach;

    private final String cooldownKey;

    private final IntSupplier cooldown;

    private final BiConsumer<E, LivingEntity> onStart;

    private IntSupplier recovery = () -> 0;

    private int strikeWindow;

    private double approachSpeed = 1.2D;

    private Contact<E> contact;

    private BiConsumer<E, LivingEntity> strike = (agent, target) -> {
        agent.swing(InteractionHand.MAIN_HAND);
        agent.doHurtTarget(target);
    };

    private int ticks;

    private int windupTicks;

    private int totalTicks;

    private boolean resolved;

    public WindupMeleeAction(
        String name,
        int priority,
        IntSupplier windup,
        double reach,
        String cooldownKey,
        IntSupplier cooldown,
        BiConsumer<E, LivingEntity> onStart
    ) {
        super(name, priority, InterruptCategory.LOCKED);
        this.windup = windup;
        this.reach = reach;
        this.cooldownKey = cooldownKey;
        this.cooldown = cooldown;
        this.onStart = onStart;
    }

    public WindupMeleeAction<E, G> recovery(IntSupplier recovery) {
        this.recovery = recovery;
        return this;
    }

    public WindupMeleeAction<E, G> strikeWindow(int ticks) {
        this.strikeWindow = Math.max(0, ticks);
        return this;
    }

    public WindupMeleeAction<E, G> approachSpeed(double speed) {
        this.approachSpeed = speed;
        return this;
    }

    public WindupMeleeAction<E, G> contact(Contact<E> contact) {
        this.contact = contact;
        return this;
    }

    public WindupMeleeAction<E, G> strike(BiConsumer<E, LivingEntity> strike) {
        this.strike = strike;
        return this;
    }

    public String cooldownKey() {
        return cooldownKey;
    }

    public boolean inReach(E agent, LivingEntity target) {
        return inReach(agent, target, 0.0D);
    }

    public boolean canStart(E agent, LivingEntity target) {
        return inReach(agent, target, 0.75D);
    }

    private boolean inReach(E agent, LivingEntity target, double extra) {
        double r = reach + extra + agent.getBbWidth() * 0.5D + target.getBbWidth() * 0.5D;
        return agent.distanceToSqr(target) <= r * r;
    }

    private boolean connects(E agent, LivingEntity target) {
        if (!agent.hasLineOfSight(target)) {
            return false;
        }
        BooleanSupplier fallback = () -> inReach(agent, target, 0.35D);
        return contact == null ? fallback.getAsBoolean() : contact.test(agent, target, fallback);
    }

    @Override
    public void start(E agent, Blackboard blackboard, CooldownTracker cooldowns) {
        ticks = 0;
        resolved = false;
        windupTicks = Math.max(1, windup.getAsInt());
        totalTicks = windupTicks + Math.max(strikeWindow, recovery.getAsInt());
        var target = blackboard.get(CommonBlackboardKeys.TARGET);
        if (target != null) {
            onStart.accept(agent, target);
        }
    }

    @Override
    public ActionOutcome<G> tick(E agent, Blackboard blackboard, CooldownTracker cooldowns) {
        var target = blackboard.get(CommonBlackboardKeys.TARGET);
        if (target == null || !target.isAlive()) {
            if (resolved) {
                return CortexGlue.done();
            }
            cooldowns.set(cooldownKey, missCooldown());
            return CortexGlue.failed(PlanFailureReason.FAILED_TARGET_LOST, agent.blockPosition());
        }
        agent.getLookControl().setLookAt(target, 60.0F, 60.0F);
        if (agent instanceof PathogenMob<?, ?> mob && mob.canClimbSurfaces()) {
            mob.faceTarget(target);
        }
        ticks++;
        if (!resolved) {
            if (ticks < windupTicks) {
                approach(agent, target);
                return CortexGlue.running();
            }
            agent.getNavigation().stop();
            if (connects(agent, target)) {
                strike.accept(agent, target);
                cooldowns.set(cooldownKey, cooldown.getAsInt());
                resolved = true;
            } else if (ticks >= windupTicks + strikeWindow) {
                cooldowns.set(cooldownKey, missCooldown());
                resolved = true;
            } else {
                return CortexGlue.running();
            }
        }
        if (ticks >= totalTicks) {
            return CortexGlue.done();
        }
        agent.getNavigation().stop();
        return CortexGlue.running();
    }

    private void approach(E agent, LivingEntity target) {
        var reached = inReach(agent, target);
        if (!SurfaceDestinations.canClimb(agent)) {
            if (!reached) {
                agent.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), approachSpeed);
            }
        } else if (reached) {
            agent.getNavigation().stop();
        } else {
            agent.getNavigation().moveTo(target, approachSpeed);
        }
    }

    private int missCooldown() {
        return Math.max(4, cooldown.getAsInt() / 3);
    }
}
