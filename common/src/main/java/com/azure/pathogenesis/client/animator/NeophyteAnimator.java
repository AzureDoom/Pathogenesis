package com.azure.pathogenesis.client.animator;

import com.azure.pathogenesis.entity.NeophyteEntity;
import com.azure.pathogenesis.entity.anim.PathogenAnimationDispatcher;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.pose.AzPoseModifierRegistry;
import mod.azure.ovomorphosis.client.StrideMatcher;
import mod.azure.ovomorphosis.client.pose.SurfaceConformModifier;
import mod.azure.ovomorphosis.client.pose.SurfaceConformSolver;
import mod.azure.ovomorphosis.client.pose.SurfaceLimbModifier;

import java.util.Locale;
import java.util.Map;

public class NeophyteAnimator extends PathogenEntityAnimator<NeophyteEntity> {

    private static final Map<String, StrideMatcher.Stride> STRIDES = Map.of(
        PathogenAnimationDispatcher.WALK,
        new StrideMatcher.Stride(0.027D, 3.0D),
        PathogenAnimationDispatcher.RUN,
        new StrideMatcher.Stride(0.13D, 2.75D)
    );

    @Override
    public void registerControllers(AzAnimationControllerContainer<NeophyteEntity> container) {
        super.registerControllers(container);
        addUpdateHook(new StrideMatcher<>(container.getOrNull(PathogenAnimationDispatcher.CONTROLLER), STRIDES));
    }

    @Override
    protected void registerPoseModifiers(AzPoseModifierRegistry<NeophyteEntity> modifiers) {
        modifiers.add(
            "tail_surface",
            new SurfaceConformModifier<NeophyteEntity>(
                SurfaceConformSolver.Mode.WRAP,
                7.0F,
                1.0F,
                "gTail",
                "gTail2",
                "gTail3",
                "gTail4",
                "gTail5",
                "gTail6",
                "gTail7",
                "gTail8"
            ).onlyWhenClinging()
        ).priority(50);
        modifiers.add(
            "body_surface",
            new SurfaceConformModifier<NeophyteEntity>(
                SurfaceConformSolver.Mode.WRAP,
                -3.0F,
                2.5F,
                "gStomach",
                "gChest",
                "gNeck",
                "gHead"
            ).onlyWhenClinging()
        ).priority(50);

        for (var side : new String[] { "Left", "Right" }) {
            modifiers.add(
                side.toLowerCase(Locale.ROOT) + "_arm_surface",
                new SurfaceLimbModifier<NeophyteEntity>(
                    "g" + side + "Bicep",
                    "g" + side + "Forearm",
                    "g" + side + "Hand"
                )
            ).priority(60);
            modifiers.add(
                side.toLowerCase(Locale.ROOT) + "_leg_surface",
                new SurfaceLimbModifier<NeophyteEntity>(
                    "g" + side + "Thigh",
                    "g" + side + "Shin",
                    "g" + side + "Foot"
                )
            ).priority(60);
        }
    }
}
