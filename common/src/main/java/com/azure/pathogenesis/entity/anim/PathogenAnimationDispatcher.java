package com.azure.pathogenesis.entity.anim;

import mod.azure.azurelib.common.animation.dispatch.command.AzCommand;
import mod.azure.azurelib.common.animation.play_behavior.AzPlayBehavior;
import mod.azure.azurelib.common.animation.play_behavior.AzPlayBehaviors;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

public class PathogenAnimationDispatcher {

    public static final String CONTROLLER = "base_controller";

    private static final String IDLE = "idle";

    private static final String WALK = "walk";

    private static final String RUN = "run";

    private static final double MOVE_START_SPEED = 0.03D;

    private static final double MOVE_STOP_SPEED = 0.012D;

    private static final double RUN_MODIFIER = 1.15D;

    private static final double WALK_REFERENCE_MODIFIER = 0.9D;

    private static final double RUN_REFERENCE_MODIFIER = 1.35D;

    private static final float LOOP_TRANSITION = 4.0F;

    private static final float ONE_SHOT_TRANSITION = 2.0F;

    private static final float FIDGET_TRANSITION = 6.0F;

    private static final int RESYNC_DELAY = 5;

    private record Fidget(
        String animation,
        int lengthTicks
    ) {}

    private final Mob entity;

    private final double runSpeed;

    private final List<Fidget> fidgets = new ArrayList<>();

    private BooleanSupplier fidgetCondition = () -> true;

    private double smoothedSpeed;

    private String locomotion = "";

    private String pending = "";

    private int pendingTicks;

    private float loopSpeed = 1.0F;

    private int lockTicks;

    private int fidgetTicks;

    private int idleTicks;

    private int resyncTicks;

    public PathogenAnimationDispatcher(Mob entity, double runSpeed) {
        this.entity = entity;
        this.runSpeed = runSpeed;
    }

    public PathogenAnimationDispatcher withFidget(String animation, int lengthTicks) {
        fidgets.add(new Fidget(animation, lengthTicks));
        return this;
    }

    public PathogenAnimationDispatcher fidgetWhen(BooleanSupplier condition) {
        this.fidgetCondition = condition;
        return this;
    }

    public void resync() {
        resyncTicks = RESYNC_DELAY;
    }

    public boolean isLocked() {
        return lockTicks > 0;
    }

    public void tick() {
        var dx = entity.getX() - entity.xo;
        var dz = entity.getZ() - entity.zo;
        smoothedSpeed = smoothedSpeed * 0.6D + Math.sqrt(dx * dx + dz * dz) * 0.4D;

        if (resyncTicks > 0 && --resyncTicks == 0 && lockTicks == 0 && fidgetTicks == 0 && !locomotion.isEmpty()) {
            sendLoop(locomotion, loopSpeed);
        }

        if (lockTicks > 0) {
            if (--lockTicks == 0) {
                locomotion = "";
            }
            return;
        }

        var desired = desiredLocomotion();

        if (fidgetTicks > 0) {
            if (!desired.equals(IDLE) || !fidgetCondition.getAsBoolean()) {
                fidgetTicks = 0;
                locomotion = "";
            } else {
                if (--fidgetTicks == 0) {
                    locomotion = "";
                }
                return;
            }
        }

        if (locomotion.isEmpty()) {
            switchTo(desired);
            return;
        }

        if (desired.equals(locomotion)) {
            pending = "";
            pendingTicks = 0;
            tickFidgets();
            return;
        }

        if (!desired.equals(pending)) {
            pending = desired;
            pendingTicks = 0;
        }
        if (++pendingTicks >= debounceTicks(desired)) {
            switchTo(desired);
        }
    }

    public void playOnce(String animation, int holdTicks) {
        lockTicks = Math.max(1, holdTicks);
        fidgetTicks = 0;
        locomotion = "";
        pending = "";
        pendingTicks = 0;
        send(animation, AzPlayBehaviors.PLAY_ONCE, null, 1.0D, ONE_SHOT_TRANSITION);
    }

    private String desiredLocomotion() {
        var resting = locomotion.isEmpty() || locomotion.equals(IDLE);
        if (smoothedSpeed < (resting ? MOVE_START_SPEED : MOVE_STOP_SPEED)) {
            return IDLE;
        }
        var modifier = entity.getMoveControl().getSpeedModifier();
        var threshold = locomotion.equals(RUN) ? runSpeed * 0.8D : runSpeed;
        return modifier >= RUN_MODIFIER || smoothedSpeed > threshold ? RUN : WALK;
    }

    private int debounceTicks(String next) {
        if (next.equals(IDLE)) {
            return 6;
        }
        return locomotion.equals(IDLE) ? 2 : 4;
    }

    private void switchTo(String animation) {
        locomotion = animation;
        pending = "";
        pendingTicks = 0;
        idleTicks = 0;
        loopSpeed = playbackSpeed(animation);
        sendLoop(animation, loopSpeed);
    }

    private void tickFidgets() {
        if (fidgets.isEmpty() || !locomotion.equals(IDLE)) {
            return;
        }
        if (++idleTicks < 100 || entity.getRandom().nextInt(120) != 0 || !fidgetCondition.getAsBoolean()) {
            return;
        }
        var fidget = fidgets.get(entity.getRandom().nextInt(fidgets.size()));
        idleTicks = 0;
        fidgetTicks = fidget.lengthTicks();
        send(fidget.animation(), AzPlayBehaviors.PLAY_ONCE, null, 1.0D, FIDGET_TRANSITION);
    }

    private float playbackSpeed(String animation) {
        if (animation.equals(IDLE)) {
            return 1.0F;
        }
        var reference = animation.equals(RUN) ? RUN_REFERENCE_MODIFIER : WALK_REFERENCE_MODIFIER;
        var modifier = Mth.clamp(entity.getMoveControl().getSpeedModifier(), 0.6D, 2.0D);
        var scale = Math.max(0.25F, entity.getScale());
        var speed = Mth.clamp(modifier / reference / scale, 0.65D, 1.8D);
        return Math.round(speed * 20.0D) / 20.0F;
    }

    private void sendLoop(String animation, float speed) {
        send(animation, AzPlayBehaviors.LOOP, speed, null, LOOP_TRANSITION);
    }

    private void send(
        String animation,
        AzPlayBehavior behavior,
        Float controllerSpeed,
        Double stageSpeed,
        float transition
    ) {
        var builder = AzCommand.controllerBuilder();
        if (controllerSpeed != null) {
            builder.setSpeed(CONTROLLER, controllerSpeed);
        }
        builder.playSequence(CONTROLLER, sequence -> sequence.queue(animation, properties -> {
            var stage = properties.withPlayBehavior(behavior).withTransitionLength(transition);
            return stageSpeed == null ? stage : stage.withAnimationSpeed(stageSpeed);
        }));
        builder.build().sendForEntity(entity);
    }
}
