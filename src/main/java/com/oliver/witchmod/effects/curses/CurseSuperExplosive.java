package com.oliver.witchmod.effects.curses;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EntityBasedExplosionDamageCalculator;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.Curses;
import net.minecraft.tags.DamageTypeTags;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * you're a bit of a hazard. every hit you take has a small constant chance of you just going off, a real explosion. you
 * only take a fraction of it, everyone else gets the whole thing
 */
public final class CurseSuperExplosive extends Effect {
    public CurseSuperExplosive() {
        super(EffectCategory.CURSE, EffectCostTier.MAJOR, 60, () -> Items.TNT);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public static void detonate(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.explode(
                // null source on purpose, explosion skips its source entity so you'd take nothing otherwise
                null,
                level.damageSources().explosion(null, player),
                new SelfSparingBlast(player),
                player.getX(), player.getY(), player.getZ(),
                Config.SUPER_EXPLOSIVE_POWER.get().floatValue(),
                false,
                Level.ExplosionInteraction.MOB);  // mob = vanilla's mobgriefing gate
        Curses.SUPER_EXPLOSIVE.value().markDiscoveredByVictim(player);
    }

    /** a normal explosion except the owner only takes a share and everyone's thrown harder */
    private static final class SelfSparingBlast extends EntityBasedExplosionDamageCalculator {
        private final Entity owner;

        private SelfSparingBlast(Entity owner) {
            super(owner);
            this.owner = owner;
        }

        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity entity) {
            float damage = super.getEntityDamageAmount(explosion, entity);
            if (entity != owner) {
                return damage;  // bystanders get the lot
            }
            return damage * (Config.SUPER_EXPLOSIVE_SELF_DAMAGE_PERCENT.get() / 100.0F);
        }

        @Override
        public float getKnockbackMultiplier(Entity entity) {
            return Config.SUPER_EXPLOSIVE_KNOCKBACK_MULTIPLIER.get().floatValue();
        }
    }

    /** never from explosion damage, or your own blast would chain */
    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        if (!event.getSource().is(DamageTypeTags.IS_EXPLOSION)
                && self.getRandom().nextInt(100) < Config.SUPER_EXPLOSIVE_CHANCE_PERCENT.get()) {
            detonate(self);
        }
    }
}
