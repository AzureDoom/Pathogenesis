package com.azure.pathogenesis.client.renderer;

import com.azure.pathogenesis.client.PathogenResources;
import com.azure.pathogenesis.client.animator.BloodbursterAnimator;
import com.azure.pathogenesis.client.renderer.layer.BloodLayer;
import com.azure.pathogenesis.entity.BloodbursterEntity;
import mod.azure.azurelib.common.render.entity.AzEntityRenderer;
import mod.azure.azurelib.common.render.entity.AzEntityRendererConfig;
import mod.azure.azurelib.common.render.lod.AzLodConfig;
import mod.azure.ovomorphosis.client.XenoModelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public class BloodbursterRenderer extends AzEntityRenderer<BloodbursterEntity> {

    public BloodbursterRenderer(EntityRendererProvider.Context context) {
        super(
            AzEntityRendererConfig.<BloodbursterEntity>builder(
                PathogenResources.BLOODBURSTER.geo(),
                PathogenResources.BLOODBURSTER.texture()
            )
                .setAnimatorProvider(BloodbursterAnimator::new)
                .setModelRenderer(XenoModelRenderer::new)
                .addRenderLayer(new BloodLayer<>())
                .setRenderType(RenderType.entityTranslucent(PathogenResources.BLOODBURSTER.texture()))
                .withLodConfig(AzLodConfig.DEFAULT)
                .build(),
            context
        );
    }
}
