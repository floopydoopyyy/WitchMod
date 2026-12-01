package com.oliver.witchmod.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;

import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.entities.BodyguardEntity;

/** the bodyguard, a vanilla skeleton in iron armour and sunglasses. hired muscle, nothing fancy */
public final class BodyguardRenderer extends HumanoidMobRenderer<BodyguardEntity, BodyguardModel<BodyguardEntity>> {
    public static final ModelLayerLocation SUNGLASSES_LAYER = new ModelLayerLocation(
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "bodyguard"), "sunglasses");

    private static final ResourceLocation TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/skeleton/skeleton.png");

    public BodyguardRenderer(EntityRendererProvider.Context context) {
        // the skeleton layer has the thin arms, the model fixes the held item pose
        super(context, new BodyguardModel<>(context.bakeLayer(ModelLayers.SKELETON)), 0.5F);
        addLayer(new HumanoidArmorLayer<>(this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                context.getModelManager()));
        addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
        addLayer(new SunglassesLayer<>(this, context.getModelSet()));
    }

    public static LayerDefinition createSunglassesLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        // nudged out to -4.9 so it doesnt clip the face
        root.addOrReplaceChild("glasses",
                CubeListBuilder.create().texOffs(0, 0)
                        .addBox(-4.0F, -5.0F, -4.9F, 8.0F, 2.0F, 0.6F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 32, 32);
    }

    @Override
    public ResourceLocation getTextureLocation(BodyguardEntity entity) {
        return TEXTURE;
    }
}
