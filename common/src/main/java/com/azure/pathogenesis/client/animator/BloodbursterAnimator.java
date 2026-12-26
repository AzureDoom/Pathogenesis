package com.azure.pathogenesis.client.animator;

import com.azure.pathogenesis.entity.BloodbursterEntity;
import com.azure.pathogenesis.entity.anim.PathogenAnimationDispatcher;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.pose.AzPoseModifierRegistry;
import mod.azure.ovomorphosis.client.StrideMatcher;
import mod.azure.ovomorphosis.client.pose.SurfaceLimbModifier;

import java.util.Locale;
import java.util.Map;

public class BloodbursterAnimator extends PathogenEntityAnimator<BloodbursterEntity> {

    private static final Map<String, StrideMatcher.Stride> STRIDES = Map.of(
        PathogenAnimationDispatcher.WALK,
        new StrideMatcher.Stride(0.0105D, 5.0D),
        PathogenAnimationDispatcher.RUN,
        new StrideMatcher.Stride(0.075D, 4.0D)
    );

    @Override
    public void registerControllers(AzAnimationControllerContainer<BloodbursterEntity> container) {
        super.registerControllers(container);
        addUpdateHook(new StrideMatcher<>(container.getOrNull(PathogenAnimationDispatcher.CONTROLLER), STRIDES));
    }

    @Override
    protected void registerPoseModifiers(AzPoseModifierRegistry<BloodbursterEntity> modifiers) {
        for (var side : new String[] { "Left", "Right" }) {
            modifiers.add(
                side.toLowerCase(Locale.ROOT) + "_arm_surface",
                new SurfaceLimbModifier<BloodbursterEntity>(
                    "g" + side + "Bicep",
                    "g" + side + "Forearm",
                    "g" + side + "Hand"
                )
            ).priority(60);
            modifiers.add(
                side.toLowerCase(Locale.ROOT) + "_leg_surface",
                new SurfaceLimbModifier<BloodbursterEntity>(
                    "g" + side + "Thigh",
                    "g" + side + "Shin",
                    "g" + side + "Foot"
                )
            ).priority(60);
        }
    }
}
