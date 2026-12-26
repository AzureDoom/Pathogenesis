package com.azure.pathogenesis.entity;

import com.azure.azurecortex.api.behavior.BehaviorNode;
import com.azure.azurecortex.api.blackboard.CommonBlackboardKeys;
import com.azure.azurecortex.goap.GoalPlanner;
import com.azure.azurecortex.sensing.TargetSensor;
import com.azure.pathogenesis.Pathogenesis;
import com.azure.pathogenesis.entity.ai.common.*;
import com.azure.pathogenesis.entity.ai.neophyte.NeophyteGoal;
import com.azure.pathogenesis.entity.ai.neophyte.NeophyteGoalPlanner;
import com.azure.pathogenesis.entity.ai.neophyte.NeophyteTree;
import com.azure.pathogenesis.entity.anim.PathogenAnimationDispatcher;
import com.azure.pathogenesis.registry.PathogenEntities;
import com.azure.pathogenesis.registry.PathogenSounds;
import com.azure.pathogenesis.registry.PathogenTags;
import mod.azure.azurelib.common.hitbox.AzHitboxHolder;
import mod.azure.azurelib.common.hitbox.AzHitboxSet;
import mod.azure.azurelib.common.hitbox.AzHitboxes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

public class NeophyteEntity extends MaturingPathogenMob<NeophyteEntity, NeophyteGoal> implements HearingMob, ScentFollower, AzHitboxHolder {

    public static final String TAIL_TAG = "tail";

    private static final double MAX_CRAWL_SPEED = 0.24D;

    public enum Attack {

        RIGHT_CLAW("attack_right", 8, 19, "right_claw", 1.2D),
        LEFT_CLAW("attack_left", 8, 19, "left_claw", 1.2D),
        TAIL_SWEEP("attack_tail", 10, 23, null, 2.0D);

        private final String animation;

        private final int impactTick;

        private final int lengthTicks;

        private final String hitbox;

        private final double reach;

        Attack(String animation, int impactTick, int lengthTicks, String hitbox, double reach) {
            this.animation = animation;
            this.impactTick = impactTick;
            this.lengthTicks = lengthTicks;
            this.hitbox = hitbox;
            this.reach = reach;
        }

        public String animation() {
            return animation;
        }

        public int impactTick() {
            return impactTick;
        }

        public int lengthTicks() {
            return lengthTicks;
        }

        public double reach() {
            return reach;
        }
    }

    private static final AzHitboxSet HITBOXES = createHitboxes();

    private final HearingState<NeophyteEntity> hearing = new HearingState<>(this);

    private final PathogenAnimationDispatcher animations = new PathogenAnimationDispatcher(this, 0.115D)
        .crawlingWith(PathogenAnimationDispatcher.RUN, 3.5D)
        .withFidget("idle_look_around", 92)
        .withFidget("idle_sniff", 104)
        .withFidget("idle_sit", 144)
        .fidgetWhen(() -> !this.runtime.getBlackboard().has(CommonBlackboardKeys.TARGET));

    private final ScentTracker scent = new ScentTracker();

    public NeophyteEntity(EntityType<? extends NeophyteEntity> type, Level level) {
        super(type, level);
        this.xpReward = 10;
        this.probes.add(agent -> CortexGlue.healthFraction(agent) <= PathogenBlackboardKeys.RETREAT_HEALTH);
        this.runtime.addPeriodicHook("neophyte_scent", 40, (agent, blackboard) -> {
            if (
                blackboard.get(CommonBlackboardKeys.ACTIVE_GOAL_TYPE) instanceof PathogenGoal goal && goal.isPassive()
            ) {
                agent.scent.sniff(agent);
            }
        });
    }

    @Override
    protected TargetSensor<NeophyteEntity> createSensor() {
        return new TargetSensor<>(
            TargetSensor.nearestMatching(
                Pathogenesis.getConfig().entityConfigs.neophyteConfigs.neophyteHostileRange,
                this::isValidPrey
            ),
            10,
            TargetSensor.lineOfSight()
        );
    }

    @Override
    protected BehaviorNode<NeophyteEntity, NeophyteGoal> createTree() {
        return NeophyteTree.create();
    }

    @Override
    protected GoalPlanner<NeophyteEntity, NeophyteGoal> createPlanner() {
        return new NeophyteGoalPlanner();
    }

    public static AttributeSupplier.Builder createAttributes() {
        var config = Pathogenesis.getConfig().entityConfigs.neophyteConfigs;
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, config.neophyteHealth)
            .add(Attributes.MOVEMENT_SPEED, config.neophyteMovementSpeed)
            .add(Attributes.ATTACK_DAMAGE, config.neophyteAttackDamage)
            .add(Attributes.ARMOR, config.neophyteArmor)
            .add(Attributes.ARMOR_TOUGHNESS, config.neophyteArmorToughness)
            .add(Attributes.KNOCKBACK_RESISTANCE, config.neophyteKnockbackRes)
            .add(Attributes.FOLLOW_RANGE, config.neophyteHostileRange * 1.25D)
            .add(Attributes.STEP_HEIGHT, 1.0D)
            .add(Attributes.SAFE_FALL_DISTANCE, 5.0D);
    }

    @Override
    public boolean canClimbSurfaces() {
        return true;
    }

    @Override
    public double getMaxCrawlSpeed() {
        return MAX_CRAWL_SPEED;
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    @Override
    protected int growthTime() {
        return Pathogenesis.getConfig().lifecycleConfigs.neophyteGrowthTime;
    }

    @Override
    protected float minScale() {
        return 0.8F;
    }

    @Override
    protected float maxScale() {
        return 1.1F;
    }

    public boolean isValidPrey(LivingEntity entity) {
        if (!entity.isAlive() || entity instanceof SoundListener) {
            return false;
        }
        if (entity.getType().is(PathogenTags.Entities.ALIEN_ORGANISMS)) {
            return false;
        }
        if (entity instanceof Player player) {
            return !player.isCreative() && !player.isSpectator();
        }
        return entity.getType().is(PathogenTags.Entities.NEOMORPH_TARGETS);
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        var hurt = super.hurt(source, amount);
        if (
            hurt && !level().isClientSide() && source.getEntity() instanceof LivingEntity attacker && isValidPrey(
                attacker
            )
        ) {
            runtime.getBlackboard().set(CommonBlackboardKeys.TARGET, attacker);
        }
        return hurt;
    }

    @Override
    public HearingState<NeophyteEntity> hearing() {
        return hearing;
    }

    @Override
    public ScentTracker scent() {
        return scent;
    }

    private static AzHitboxSet createHitboxes() {
        var builder = AzHitboxSet.builder()
            .add("head", "gHead", h -> h.damageMultiplier(1.5F).tag("weak_point"))
            .add("neck", "gNeck", h -> h.inflate(0.5F))
            .add("chest", "gChest", h -> h.inflate(0.25F))
            .add("stomach", "gStomach", h -> h.inflate(0.5F))
            .add("waist", "gWaist", h -> h.inflate(0.25F))
            .add("right_bicep", "gRightBicep", h -> h.inflate(0.5F).damageMultiplier(0.85F))
            .add("right_forearm", "gRightForearm", h -> h.inflate(0.5F).damageMultiplier(0.85F))
            .add("right_hand", "gRightHand", h -> h.inflate(0.5F).damageMultiplier(0.85F))
            .add("left_bicep", "gLeftBicep", h -> h.inflate(0.5F).damageMultiplier(0.85F))
            .add("left_forearm", "gLeftForearm", h -> h.inflate(0.5F).damageMultiplier(0.85F))
            .add("left_hand", "gLeftHand", h -> h.inflate(0.5F).damageMultiplier(0.85F))
            .add("right_thigh", "gRightThigh", h -> h.inflate(0.25F).damageMultiplier(0.85F))
            .add("right_shin", "gRightShin", h -> h.inflate(0.25F).damageMultiplier(0.85F))
            .add("right_ankle", "gRightAnkle", h -> h.inflate(0.25F).damageMultiplier(0.85F))
            .add("left_thigh", "gLeftThigh", h -> h.inflate(0.25F).damageMultiplier(0.85F))
            .add("left_shin", "gLeftShin", h -> h.inflate(0.25F).damageMultiplier(0.85F))
            .add("left_ankle", "gLeftAnkle", h -> h.inflate(0.25F).damageMultiplier(0.85F))
            .add(
                Attack.RIGHT_CLAW.hitbox,
                "gRightHand",
                h -> h.anchor().size(4.0F, 7.0F, 4.0F).offset(0.0F, -2.5F, 0.0F)
            )
            .add(
                Attack.LEFT_CLAW.hitbox,
                "gLeftHand",
                h -> h.anchor().size(4.0F, 7.0F, 4.0F).offset(0.0F, -2.5F, 0.0F)
            );
        for (int i = 1; i <= 8; i++) {
            var bone = i == 1 ? "gTail" : "gTail" + i;
            var inflate = i == 8 ? 1.0F : 0.75F;
            builder.add("tail_" + i, bone, h -> h.inflate(inflate).damageMultiplier(0.75F).tag(TAIL_TAG));
        }
        return builder.build();
    }

    @Override
    public AzHitboxSet getHitboxSet() {
        return HITBOXES;
    }

    @Override
    public @NotNull AABB getBoundingBoxForCulling() {
        return AzHitboxes.getCullingBox(this, super.getBoundingBoxForCulling());
    }

    public Attack clawFor(LivingEntity target) {
        var yaw = yBodyRot * Mth.DEG_TO_RAD;
        var forwardX = -Mth.sin(yaw);
        var forwardZ = Mth.cos(yaw);
        var side = forwardX * (target.getZ() - getZ()) - forwardZ * (target.getX() - getX());
        if (Math.abs(side) < 0.15D) {
            return getRandom().nextBoolean() ? Attack.RIGHT_CLAW : Attack.LEFT_CLAW;
        }
        return side > 0.0D ? Attack.RIGHT_CLAW : Attack.LEFT_CLAW;
    }

    public void beginAttack(Attack attack) {
        animations.playOnce(attack.animation(), attack.lengthTicks());
        var pitch = attack == Attack.TAIL_SWEEP ? getVoicePitch() - 0.25F : getVoicePitch();
        playSound(PathogenSounds.NEOMORPH_ATTACK.get(), 0.8F, pitch);
    }

    public boolean attackConnects(Attack attack, LivingEntity target, BooleanSupplier fallback) {
        if (isClinging()) {
            return fallback.getAsBoolean();
        }
        var area = target.getBoundingBox().inflate(0.35D);
        if (attack == Attack.TAIL_SWEEP) {
            var tail = AzHitboxes.getActiveHitboxes(this, hitbox -> hitbox.hasTag(TAIL_TAG));
            if (tail.isEmpty()) {
                return fallback.getAsBoolean();
            }
            for (var hit : tail) {
                if (hit.box().intersects(area)) {
                    return true;
                }
            }
            return false;
        }
        var claw = AzHitboxes.getWorldBox(this, attack.hitbox);
        if (claw == null) {
            return fallback.getAsBoolean();
        }
        return claw.intersects(area);
    }

    public void strike(Attack attack, LivingEntity target) {
        swing(attack == Attack.LEFT_CLAW ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (doHurtTarget(target) && attack == Attack.TAIL_SWEEP) {
            target.knockback(0.9D, getX() - target.getX(), getZ() - target.getZ());
        }
    }

    @Override
    public void startSeenByPlayer(@NotNull ServerPlayer player) {
        super.startSeenByPlayer(player);
        animations.resync();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() || !isAlive()) {
            return;
        }
        if (tickGrowth((ServerLevel) level())) {
            return;
        }
        tickBrain(() -> runtime.getBlackboard().has(CommonBlackboardKeys.TARGET) || scent.consumeNew());
        animations.tick();
    }

    @Override
    public void mature(ServerLevel level) {
        transformInto(
            level,
            PathogenEntities.NEOMORPH.get(),
            0.8D,
            0.6D,
            PathogenSounds.NEOMORPH_SCREECH.get(),
            1.5F,
            1.1F
        );
    }

    @Override
    public boolean killedEntity(@NotNull ServerLevel level, @NotNull LivingEntity entity) {
        if (entity.getType().is(PathogenTags.Entities.NEOMORPH_TARGETS) || entity instanceof Player) {
            feed(level, entity, 4.0F);
        }
        return super.killedEntity(level, entity);
    }

    @Override
    public float getVoicePitch() {
        return super.getVoicePitch() + 0.3F;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return PathogenSounds.NEOMORPH_AMBIENT.get();
    }

    @Override
    protected @NotNull SoundEvent getHurtSound(@NotNull DamageSource source) {
        return PathogenSounds.NEOMORPH_HURT.get();
    }

    @Override
    protected @NotNull SoundEvent getDeathSound() {
        return PathogenSounds.NEOMORPH_DEATH.get();
    }
}
