package com.azure.pathogenesis.entity.anim;

import com.azure.pathogenesis.entity.PathogenMob;
import mod.azure.azurelib.common.animation.dispatch.command.AzCommand;
import mod.azure.azurelib.common.animation.play_behavior.AzPlayBehavior;
import mod.azure.azurelib.common.animation.play_behavior.AzPlayBehaviors;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

public class PathogenAnimationDispatcher {

    public static final String CONTROLLER = "base_controller";

    private static final String IDLE = "idle";

    private static final String CRAWL_HOLD = "crawl_hold";

    public static final String WALK = "walk";

    public static final String RUN = "run";

    private static final double MOVE_START_SPEED = 0.02D;

    private static final double MOVE_STOP_SPEED = 0.012D;

    private static final float LOOP_TRANSITION = 4.0F;

    private static final float ONE_SHOT_TRANSITION = 2.0F;

    private static final float FIDGET_TRANSITION = 6.0F;

    private static final int RESYNC_DELAY = 5;

    private record Fidget(
        String animation,
        int lengthTicks
    ) {}

    private final PathogenMob<?, ?> entity;

    private final double runSpeed;

    private final List<Fidget> fidgets = new ArrayList<>();

    private BooleanSupplier fidgetCondition = () -> true;

    private String crawlAnimation = "";

    private double crawlHoldTick;

    private double smoothedSpeed;

    private String locomotion = "";

    private String pending = "";

    private int pendingTicks;

    private int lockTicks;

    private int fidgetTicks;

    private int idleTicks;

    private int resyncTicks;

    public PathogenAnimationDispatcher(PathogenMob<?, ?> entity, double runSpeed) {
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

    public PathogenAnimationDispatcher crawlingWith(String animation, double holdTick) {
        this.crawlAnimation = animation;
        this.crawlHoldTick = holdTick;
        return this;
    }

    public void resync() {
        resyncTicks = RESYNC_DELAY;
    }

    public boolean isLocked() {
        return lockTicks > 0;
    }

    public void tick() {
        smoothedSpeed = smoothedSpeed * 0.6D + entity.movedDistance() * 0.4D;

        if (resyncTicks > 0 && --resyncTicks == 0 && lockTicks == 0 && fidgetTicks == 0 && !locomotion.isEmpty()) {
            sendLoop(locomotion);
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
        send(animation, AzPlayBehaviors.PLAY_ONCE, 1.0D, ONE_SHOT_TRANSITION);
    }

    private String desiredLocomotion() {
        var crawling = entity.isCompact() && !crawlAnimation.isEmpty();
        var resting = locomotion.isEmpty() || isResting(locomotion);
        if (smoothedSpeed < (resting ? MOVE_START_SPEED : MOVE_STOP_SPEED)) {
            return crawling ? CRAWL_HOLD : IDLE;
        }
        if (crawling) {
            return crawlAnimation;
        }
        var threshold = locomotion.equals(RUN) ? runSpeed * 0.8D : runSpeed;
        return smoothedSpeed > threshold ? RUN : WALK;
    }

    private static boolean isResting(String animation) {
        return animation.equals(IDLE) || animation.equals(CRAWL_HOLD);
    }

    private int debounceTicks(String next) {
        if (isResting(next)) {
            return 6;
        }
        return isResting(locomotion) ? 2 : 4;
    }

    private void switchTo(String animation) {
        locomotion = animation;
        pending = "";
        pendingTicks = 0;
        idleTicks = 0;
        sendLoop(animation);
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
        send(fidget.animation(), AzPlayBehaviors.PLAY_ONCE, 1.0D, FIDGET_TRANSITION);
    }

    private void sendLoop(String animation) {
        if (animation.equals(CRAWL_HOLD)) {
            AzCommand.controllerBuilder()
                .playSequence(
                    CONTROLLER,
                    sequence -> sequence.queue(
                        crawlAnimation,
                        properties -> properties.withPlayBehavior(AzPlayBehaviors.FREEZE_ON_FRAME)
                            .withTransitionLength(LOOP_TRANSITION)
                            .withFreezeTickOffset(crawlHoldTick)
                    )
                )
                .build()
                .sendForEntity(entity);
            return;
        }
        send(animation, AzPlayBehaviors.LOOP, null, LOOP_TRANSITION);
    }

    private void send(String animation, AzPlayBehavior behavior, Double stageSpeed, float transition) {
        AzCommand.controllerBuilder()
            .playSequence(CONTROLLER, sequence -> sequence.queue(animation, properties -> {
                var stage = properties.withPlayBehavior(behavior).withTransitionLength(transition);
                return stageSpeed == null ? stage : stage.withAnimationSpeed(stageSpeed);
            }))
            .build()
            .sendForEntity(entity);
    }
}
