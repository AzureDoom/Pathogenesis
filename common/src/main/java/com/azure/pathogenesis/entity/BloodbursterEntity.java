package com.azure.pathogenesis.entity;

import com.azure.azurecortex.api.behavior.BehaviorNode;
import com.azure.azurecortex.api.blackboard.CommonBlackboardKeys;
import com.azure.azurecortex.goap.GoalPlanner;
import com.azure.azurecortex.sensing.TargetSensor;
import com.azure.pathogenesis.Pathogenesis;
import com.azure.pathogenesis.entity.ai.bloodburster.BloodbursterGoal;
import com.azure.pathogenesis.entity.ai.bloodburster.BloodbursterGoalPlanner;
import com.azure.pathogenesis.entity.ai.bloodburster.BloodbursterTree;
import com.azure.pathogenesis.entity.ai.common.PathogenBlackboardKeys;
import com.azure.pathogenesis.entity.ai.common.PathogenGoal;
import com.azure.pathogenesis.entity.ai.common.ScentFollower;
import com.azure.pathogenesis.entity.ai.common.ScentTracker;
import com.azure.pathogenesis.entity.anim.PathogenAnimationDispatcher;
import com.azure.pathogenesis.registry.PathogenEntities;
import com.azure.pathogenesis.registry.PathogenSounds;
import com.azure.pathogenesis.registry.PathogenTags;
import mod.azure.azurelib.common.hitbox.AzHitboxHolder;
import mod.azure.azurelib.common.hitbox.AzHitboxSet;
import mod.azure.azurelib.common.hitbox.AzHitboxes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

public class BloodbursterEntity extends MaturingPathogenMob<BloodbursterEntity, BloodbursterGoal> implements ScentFollower, AzHitboxHolder {

    public static final int ATTACK_ANIMATION_TICKS = 18;

    public static final int BITE_IMPACT_TICK = 7;

    public static final String JAWS_HITBOX = "jaws";

    public static final String TAIL_TAG = "tail";

    private static final int SPAWN_ANIMATION_TICKS = 40;

    private static final double MAX_CRAWL_SPEED = 0.18D;

    private static final AzHitboxSet HITBOXES = createHitboxes();

    private final PathogenAnimationDispatcher animations = new PathogenAnimationDispatcher(this, 0.065D);

    private final ScentTracker scent = new ScentTracker();

    private int emergeTicks;

    public BloodbursterEntity(EntityType<? extends BloodbursterEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        this.probes.add(agent -> agent.runtime.getBlackboard().get(PathogenBlackboardKeys.THREAT) != null);
        this.runtime.addPeriodicHook(
            "bloodburster_threat_scan",
            10,
            (agent, blackboard) -> blackboard.set(PathogenBlackboardKeys.THREAT, agent.nearestThreat())
        );
        this.runtime.addPeriodicHook("bloodburster_scent", 40, (agent, blackboard) -> {
            var goal = blackboard.get(CommonBlackboardKeys.ACTIVE_GOAL_TYPE);
            if ((goal == null || goal instanceof PathogenGoal g && g.isPassive()) && !agent.isExposed()) {
                agent.scent.sniff(agent);
            }
        });
    }

    @Override
    protected TargetSensor<BloodbursterEntity> createSensor() {
        return new TargetSensor<>(
            TargetSensor.nearestMatching(
                Pathogenesis.getConfig().entityConfigs.bloodbursterConfigs.bloodbursterHostileRange,
                this::isPrey
            ),
            10,
            TargetSensor.lineOfSight()
        );
    }

    @Override
    protected BehaviorNode<BloodbursterEntity, BloodbursterGoal> createTree() {
        return BloodbursterTree.create();
    }

    @Override
    protected GoalPlanner<BloodbursterEntity, BloodbursterGoal> createPlanner() {
        return new BloodbursterGoalPlanner();
    }

    public static AttributeSupplier.Builder createAttributes() {
        var config = Pathogenesis.getConfig().entityConfigs.bloodbursterConfigs;
        return Mob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, config.bloodbursterHealth)
            .add(Attributes.ARMOR, config.bloodbursterArmor)
            .add(Attributes.ARMOR_TOUGHNESS, config.bloodbursterArmorToughness)
            .add(Attributes.KNOCKBACK_RESISTANCE, config.bloodbursterKnockbackRes)
            .add(Attributes.MOVEMENT_SPEED, config.bloodbursterMovementSpeed)
            .add(Attributes.ATTACK_DAMAGE, config.bloodbursterAttackDamage)
            .add(Attributes.FOLLOW_RANGE, config.bloodbursterHostileRange * 1.25D)
            .add(Attributes.SAFE_FALL_DISTANCE, 6.0D);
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
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(5, new RandomLookAroundGoal(this));
    }

    @Override
    protected int growthTime() {
        return Pathogenesis.getConfig().lifecycleConfigs.bloodbursterGrowthTime;
    }

    @Override
    protected float minScale() {
        return 0.55F;
    }

    @Override
    protected float maxScale() {
        return 1.35F;
    }

    public void markEmerged() {
        this.emergeTicks = SPAWN_ANIMATION_TICKS;
    }

    private static AzHitboxSet createHitboxes() {
        var builder = AzHitboxSet.builder()
            .add("head", "gHead", h -> h.damageMultiplier(1.75F).tag("weak_point"))
            .add("neck", "gNeck", h -> h.inflate(0.5F))
            .add("chest", "gChest", h -> h.inflate(0.25F))
            .add("gut", "gGut", h -> h.inflate(0.5F))
            .add("waist", "gWaist", h -> h.inflate(0.25F))
            .add("left_bicep", "gLeftBicep", h -> h.inflate(0.4F).damageMultiplier(0.85F))
            .add("left_forearm", "gLeftForearm", h -> h.inflate(0.4F).damageMultiplier(0.85F))
            .add("right_bicep", "gRightBicep", h -> h.inflate(0.4F).damageMultiplier(0.85F))
            .add("right_forearm", "gRightForearm", h -> h.inflate(0.4F).damageMultiplier(0.85F))
            .add("left_thigh", "gLeftThigh", h -> h.inflate(0.4F).damageMultiplier(0.85F))
            .add("left_shin", "gLeftShin", h -> h.inflate(0.4F).damageMultiplier(0.85F))
            .add("right_thigh", "gRightThigh", h -> h.inflate(0.4F).damageMultiplier(0.85F))
            .add("right_shin", "gRightShin", h -> h.inflate(0.4F).damageMultiplier(0.85F))
            .add(JAWS_HITBOX, "gHead", h -> h.anchor().inflate(1.5F));
        for (int i = 1; i <= 8; i++) {
            var bone = i == 1 ? "gTail" : "gTail" + i;
            builder.add("tail_" + i, bone, h -> h.inflate(0.75F).damageMultiplier(0.75F).tag(TAIL_TAG));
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

    public boolean biteConnects(LivingEntity target, BooleanSupplier fallback) {
        var jaws = AzHitboxes.getWorldBox(this, JAWS_HITBOX);
        if (jaws == null || isClinging()) {
            return fallback.getAsBoolean();
        }
        return jaws.intersects(target.getBoundingBox().inflate(0.25D));
    }

    public void beginBite() {
        animations.playOnce("attack", ATTACK_ANIMATION_TICKS);
    }

    public PathogenAnimationDispatcher animations() {
        return animations;
    }

    @Override
    public ScentTracker scent() {
        return scent;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() || !isAlive()) {
            return;
        }
        if (emergeTicks > 0) {
            if (emergeTicks-- == SPAWN_ANIMATION_TICKS) {
                animations.playOnce("spawn", SPAWN_ANIMATION_TICKS);
            }
            getNavigation().stop();
            animations.tick();
            return;
        }
        if (tickGrowth((ServerLevel) level())) {
            return;
        }
        tickBrain(() -> {
            var blackboard = runtime.getBlackboard();
            return blackboard.get(PathogenBlackboardKeys.THREAT) != null
                || isHungry() && blackboard.get(CommonBlackboardKeys.TARGET) != null
                || scent.consumeNew();
        });
        animations.tick();
    }

    @Override
    public void startSeenByPlayer(@NotNull ServerPlayer player) {
        super.startSeenByPlayer(player);
        animations.resync();
    }

    @Override
    public void mature(ServerLevel level) {
        transformInto(
            level,
            PathogenEntities.NEOPHYTE.get(),
            0.3D,
            0.3D,
            PathogenSounds.BLOODBURSTER_MATURE.get(),
            1.2F,
            1.0F
        );
    }

    public boolean isPrey(LivingEntity entity) {
        return entity != this && entity.isAlive() && entity.getType().is(PathogenTags.Entities.BLOODBURSTER_PREY);
    }

    @Nullable
    public LivingEntity nearestThreat() {
        LivingEntity nearest = null;
        var best = 12 * 12;
        for (
            var entity : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(12))
        ) {
            if (
                entity == this || !entity.isAlive() || entity.getType().is(PathogenTags.Entities.ALIEN_ORGANISMS)
                    || isPrey(entity)
            ) {
                continue;
            }
            var threatening = entity instanceof Player player
                ? !player.isCreative() && !player.isSpectator()
                : entity.getBbHeight() * entity.getBbWidth() > getBbHeight() * getBbWidth() * 2.0F
                    && !(entity instanceof Enemy);
            double distance = distanceToSqr(entity);
            if (threatening && distance < best && hasLineOfSight(entity)) {
                best = (int) distance;
                nearest = entity;
            }
        }
        return nearest;
    }

    public boolean isExposed() {
        var pos = blockPosition();
        return !isCovered(level(), pos);
    }

    public static boolean isCovered(Level level, BlockPos pos) {
        var sky = level.canSeeSky(pos);
        var light = level.getBrightness(LightLayer.BLOCK, pos);
        return (!sky || !level.isDay()) && light < 8;
    }

    @Override
    public boolean killedEntity(@NotNull ServerLevel level, @NotNull LivingEntity entity) {
        if (isPrey(entity)) {
            feed(level, entity, 2.0F);
        }
        return super.killedEntity(level, entity);
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return PathogenSounds.BLOODBURSTER_AMBIENT.get();
    }

    @Override
    protected @NotNull SoundEvent getHurtSound(@NotNull DamageSource damageSource) {
        return PathogenSounds.BLOODBURSTER_HURT.get();
    }

    @Override
    protected @NotNull SoundEvent getDeathSound() {
        return PathogenSounds.BLOODBURSTER_DEATH.get();
    }
}
