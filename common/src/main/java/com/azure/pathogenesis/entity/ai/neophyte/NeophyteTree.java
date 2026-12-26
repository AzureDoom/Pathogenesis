package com.azure.pathogenesis.entity.ai.neophyte;

import com.azure.azurecortex.action.movement.IdleAction;
import com.azure.azurecortex.action.utility.InvestigateLastSeenTargetAction;
import com.azure.azurecortex.api.behavior.BehaviorNode;
import com.azure.azurecortex.api.blackboard.CommonBlackboardKeys;
import com.azure.azurecortex.behavior.composite.PrioritySelector;
import com.azure.azurecortex.behavior.decorator.Condition;
import com.azure.azurecortex.behavior.leaf.ActionNode;
import com.azure.pathogenesis.Pathogenesis;
import com.azure.pathogenesis.config.PathogenesisConfig;
import com.azure.pathogenesis.entity.NeophyteEntity;
import com.azure.pathogenesis.entity.ai.common.DarkBiasedWanderAction;
import com.azure.pathogenesis.entity.ai.common.InvestigateScentAction;
import com.azure.pathogenesis.entity.ai.common.MoveAwayAction;
import com.azure.pathogenesis.entity.ai.common.PathogenHuntNode;
import com.azure.pathogenesis.entity.ai.common.PathogenPriorities;
import com.azure.pathogenesis.entity.ai.common.RushTargetAction;
import com.azure.pathogenesis.entity.ai.common.SurfaceDestinations;
import com.azure.pathogenesis.entity.ai.common.WindupMeleeAction;
import com.azure.pathogenesis.entity.ai.neomorph.InvestigateSoundAction;
import org.jetbrains.annotations.NotNull;

import java.util.function.IntSupplier;

public final class NeophyteTree {

    public static final String MELEE_COOLDOWN = "neophyte_melee_cd";

    public static final String TAIL_COOLDOWN = "neophyte_tail_cd";

    private NeophyteTree() {}

    private static PathogenesisConfig.EntityConfigs.NeophyteConfigs config() {
        return Pathogenesis.getConfig().entityConfigs.neophyteConfigs;
    }

    public static BehaviorNode<NeophyteEntity, NeophyteGoal> create() {
        var idle = new IdleAction<NeophyteEntity, NeophyteGoal>();
        var roam = new DarkBiasedWanderAction<NeophyteEntity, NeophyteGoal>("neophyte_roam", 5, 0.53D, 16, 240);
        var listen = new InvestigateSoundAction<NeophyteEntity, NeophyteGoal>("neophyte_investigate_sound", 7, 0.92D);
        var sniff = new InvestigateScentAction<NeophyteEntity, NeophyteGoal>(
            "neophyte_investigate_scent",
            PathogenPriorities.INVESTIGATE_SCENT,
            0.92D
        );
        var investigate = new InvestigateLastSeenTargetAction<NeophyteEntity, NeophyteGoal>(
            SurfaceDestinations::directRoute,
            0.92D,
            2,
            100,
            120,
            60,
            0.02D,
            2.0D,
            8.0D
        );
        var retreat = new MoveAwayAction<NeophyteEntity, NeophyteGoal>(
            "neophyte_retreat",
            NeophyteEntity::retreatFrom,
            1.13D,
            20.0D,
            15,
            160,
            40
        );

        var hunt = getHunt();

        return PrioritySelector.of(
            new ActionNode<>(idle, 0),
            new Condition<>(
                (a, bb, cd) -> bb.get(CommonBlackboardKeys.ACTIVE_GOAL_TYPE) == NeophyteGoal.ROAM,
                new ActionNode<>(roam, 5)
            ),
            new Condition<>(
                (a, bb, cd) -> bb.get(CommonBlackboardKeys.ACTIVE_GOAL_TYPE) == NeophyteGoal.INVESTIGATE_SCENT,
                new ActionNode<>(sniff, PathogenPriorities.INVESTIGATE_SCENT)
            ),
            new Condition<>(
                (a, bb, cd) -> bb.get(CommonBlackboardKeys.ACTIVE_GOAL_TYPE) == NeophyteGoal.INVESTIGATE_SOUND,
                new ActionNode<>(listen, 7)
            ),
            new Condition<>(
                (a, bb, cd) -> bb.get(CommonBlackboardKeys.ACTIVE_GOAL_TYPE) == NeophyteGoal.INVESTIGATE,
                new ActionNode<>(investigate, 8)
            ),
            new Condition<>(
                (a, bb, cd) -> bb.get(CommonBlackboardKeys.ACTIVE_GOAL_TYPE) == NeophyteGoal.RETREAT,
                new ActionNode<>(retreat, 40)
            ),
            hunt
        );
    }

    private static @NotNull PathogenHuntNode<NeophyteEntity, NeophyteGoal> getHunt() {
        var rightClaw = attack(
            NeophyteEntity.Attack.RIGHT_CLAW,
            MELEE_COOLDOWN,
            () -> config().neophyteAttackCooldown
        );
        var leftClaw = attack(
            NeophyteEntity.Attack.LEFT_CLAW,
            MELEE_COOLDOWN,
            () -> config().neophyteAttackCooldown
        );
        var tailSweep = attack(
            NeophyteEntity.Attack.TAIL_SWEEP,
            TAIL_COOLDOWN,
            () -> config().neophyteAttackCooldown * 3
        );
        var rush = new RushTargetAction<NeophyteEntity, NeophyteGoal>("neophyte_rush", 15, 1.09D, 8, 80);

        return new PathogenHuntNode<>(
            NeophyteGoal.HUNT,
            (agent, target, blackboard, cooldowns) -> {
                var clawRange = rightClaw.canStart(agent, target);
                if (
                    !cooldowns.isOnCooldown(TAIL_COOLDOWN) && tailSweep.canStart(agent, target)
                        && (!clawRange || agent.getRandom().nextInt(4) == 0)
                ) {
                    return tailSweep;
                }
                if (clawRange && !cooldowns.isOnCooldown(MELEE_COOLDOWN)) {
                    return agent.clawFor(target) == NeophyteEntity.Attack.RIGHT_CLAW ? rightClaw : leftClaw;
                }
                return rush;
            }
        );
    }

    private static int windup(NeophyteEntity.Attack attack) {
        return Math.max(config().neophyteAttackWindup, attack.impactTick());
    }

    private static WindupMeleeAction<NeophyteEntity, NeophyteGoal> attack(
        NeophyteEntity.Attack attack,
        String cooldownKey,
        IntSupplier cooldown
    ) {
        return new WindupMeleeAction<NeophyteEntity, NeophyteGoal>(
            "neophyte_" + attack.animation(),
            22,
            () -> windup(attack),
            attack.reach(),
            cooldownKey,
            cooldown,
            (agent, target) -> agent.beginAttack(attack)
        ).recovery(() -> Math.max(0, attack.lengthTicks() - windup(attack)))
            .strikeWindow(3)
            .approachSpeed(0.92D)
            .contact((agent, target, fallback) -> agent.attackConnects(attack, target, fallback))
            .strike((agent, target) -> agent.strike(attack, target));
    }
}
