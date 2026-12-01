package com.oliver.witchmod.client;

import net.minecraft.util.FastColor;
import net.minecraft.world.entity.LivingEntity;

import com.oliver.witchmod.entities.ShadowEntity;

/** colour overrides for body models, the tint mixin reads these */
public final class EntityTints {
    /** the shadow: see-through and purple, its renderer uses a translucent type so the alpha sticks */
    private static final int SHADOW = 0x99A060FF;
    static float shadowAlpha = 1.0F;

    private EntityTints() {}

    public static int tint(LivingEntity entity, int color) {
        if (entity instanceof ShadowEntity) {
            int alpha = Math.round(FastColor.ARGB32.alpha(SHADOW) * shadowAlpha);
            return FastColor.ARGB32.multiply(color, (alpha << 24) | (SHADOW & 0xFFFFFF));
        }
        return AllergyClient.tint(entity, color);
    }
}
