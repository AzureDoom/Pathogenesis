package com.azure.pathogenesis.client.renderer;

import com.azure.pathogenesis.client.PathogenResources;
import com.azure.pathogenesis.client.animator.NeophyteAnimator;
import com.azure.pathogenesis.entity.NeophyteEntity;
import mod.azure.azurelib.common.render.entity.AzEntityRenderer;
import mod.azure.azurelib.common.render.entity.AzEntityRendererConfig;
import mod.azure.azurelib.common.render.lod.AzLodConfig;
import mod.azure.ovomorphosis.client.XenoModelRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public class NeophyteRenderer extends AzEntityRenderer<NeophyteEntity> {

    public NeophyteRenderer(EntityRendererProvider.Context context) {
        super(
            AzEntityRendererConfig.<NeophyteEntity>builder(
                PathogenResources.NEOPHYTE.geo(),
                PathogenResources.NEOPHYTE.texture()
            )
                .setAnimatorProvider(NeophyteAnimator::new)
                .setModelRenderer(XenoModelRenderer::new)
                .withLodConfig(AzLodConfig.DEFAULT)
                .build(),
            context
        );
        this.shadowRadius = 0.45F;
    }
}
