package com.azure.pathogenesis.entity;

import com.azure.azurecortex.api.behavior.BehaviorNode;
import com.azure.azurecortex.api.blackboard.CommonBlackboardKeys;
import com.azure.azurecortex.goap.EmergencyDetector;
import com.azure.azurecortex.goap.GoalPlanner;
import com.azure.azurecortex.runtime.CortexRuntime;
import com.azure.azurecortex.sensing.TargetSensor;
import com.azure.pathogenesis.entity.ai.common.CortexGlue;
import com.azure.pathogenesis.entity.ai.common.HearingMob;
import com.azure.pathogenesis.entity.ai.common.PathogenGoal;
import com.azure.pathogenesis.entity.ai.common.SurfacePathNavigation;
import mod.azure.azurelib.common.compat.morph.AzMorphContext;
import mod.azure.ovomorphosis.entities.AbstractAlienEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.gameevent.DynamicGameEventListener;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

public abstract class PathogenMob<SELF extends PathogenMob<SELF, G>, G extends PathogenGoal> extends AbstractAlienEntity implements Enemy {

    private static final double GROUND_SPEED_FACTOR = 2.16D;

    private static final float FACE_TURN = 30.0F;

    protected final CortexRuntime<SELF, G> runtime;

    protected final GoalPlanner<SELF, G> planner;

    protected final List<EmergencyDetector.EmergencyProbe<SELF>> probes;

    @Nullable
    protected UUID originZone;

    protected PathogenMob(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.planner = createPlanner();
        this.runtime = new CortexRuntime<>(asSelf(), createSensor(), createTree());
        this.probes = new ArrayList<>(EmergencyDetector.defaultProbes());
    }

    protected abstract TargetSensor<SELF> createSensor();

    protected abstract BehaviorNode<SELF, G> createTree();

    protected abstract GoalPlanner<SELF, G> createPlanner();

    @SuppressWarnings("unchecked")
    protected final SELF asSelf() {
        return (SELF) this;
    }

    protected void tickBrain(BooleanSupplier reactive) {
        if (isNoAi()) {
            return;
        }
        CortexGlue.tickPlanner(
            asSelf(),
            runtime,
            planner,
            probes,
            goal -> goal instanceof PathogenGoal g && g.isPassive(),
            reactive.getAsBoolean()
        );
        runtime.tick();
        if (getNavigation() instanceof SurfacePathNavigation surfaces) {
            surfaces.drive();
        }
        tickSurfaceNavigation();
    }

    @Override
    protected @NotNull PathNavigation createNavigation(@NotNull Level level) {
        return canClimbSurfaces() ? new SurfacePathNavigation(this, level) : super.createNavigation(level);
    }

    public double travelSpeed(double modifier) {
        var pace = getAttributeValue(Attributes.MOVEMENT_SPEED) * modifier;
        return pace * pace * GROUND_SPEED_FACTOR;
    }

    public double movedDistance() {
        var moved = new Vec3(getX() - xo, getY() - yo, getZ() - zo);
        return isClinging() ? moved.length() : moved.horizontalDistance();
    }

    public void faceTarget(Entity target) {
        var offset = target.position().subtract(position());
        if (offset.horizontalDistanceSqr() > 1.0E-4D) {
            var wanted = (float) (Mth.atan2(offset.z, offset.x) * Mth.RAD_TO_DEG) - 90.0F;
            var yaw = Mth.approachDegrees(getYRot(), wanted, FACE_TURN);
            setYRot(yaw);
            yBodyRot = yaw;
            yHeadRot = yaw;
        }
        if (isClinging()) {
            var normal = Vec3.atLowerCornerOf(getAttachFace().getNormal());
            var along = offset.subtract(normal.scale(offset.dot(normal)));
            if (along.lengthSqr() > 0.01D) {
                setCrawlForward(along.normalize());
            }
        }
    }

    @Override
    public float maxUpStep() {
        return canClimbSurfaces() ? super.maxUpStep() : (float) getAttributeValue(Attributes.STEP_HEIGHT);
    }

    @Override
    public void aiStep() {
        updateSwingTime();
        super.aiStep();
    }

    @Override
    public void die(@NotNull DamageSource source) {
        super.die(source);
        var navigator = getSurfaceNavigator();
        if (navigator != null) {
            navigator.release();
        }
    }

    @Override
    public void onMorphTick(AzMorphContext context) {}

    @Override
    public float getWalkTargetValue(@NotNull BlockPos pos, @NotNull LevelReader level) {
        return -level.getPathfindingCostFromLightLevels(pos);
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return true;
    }

    @Override
    public @NotNull SoundSource getSoundSource() {
        return SoundSource.HOSTILE;
    }

    @Override
    protected @NotNull SoundEvent getSwimSound() {
        return SoundEvents.HOSTILE_SWIM;
    }

    @Override
    protected @NotNull SoundEvent getSwimSplashSound() {
        return SoundEvents.HOSTILE_SPLASH;
    }

    @Override
    public @NotNull Fallsounds getFallSounds() {
        return new Fallsounds(SoundEvents.HOSTILE_SMALL_FALL, SoundEvents.HOSTILE_BIG_FALL);
    }

    @Nullable
    public Entity retreatFrom() {
        var target = runtime.getBlackboard().get(CommonBlackboardKeys.TARGET);
        return target != null ? target : getLastHurtByMob();
    }

    public void setOriginZone(@Nullable UUID zone) {
        this.originZone = zone;
    }

    @Nullable
    public UUID originZone() {
        return originZone;
    }

    @Override
    public void updateDynamicGameEventListener(@NotNull BiConsumer<DynamicGameEventListener<?>, ServerLevel> consumer) {
        if (this instanceof HearingMob mob && level() instanceof ServerLevel serverLevel) {
            consumer.accept(mob.hearing().listener(), serverLevel);
        }
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (originZone != null) {
            tag.putUUID("OriginZone", originZone);
        }
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        originZone = tag.hasUUID("OriginZone") ? tag.getUUID("OriginZone") : null;
    }
}
