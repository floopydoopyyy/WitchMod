package com.oliver.witchmod.data;

import java.util.OptionalInt;

/**
 * the table modifiers, pure data. modifieritems maps the slot item to one of these, percentages stack on the base
 * curves
 */
public enum Modifier {
    CLOCK(0, 0, 0, 0) {
        @Override
        public OptionalInt fixedDurationTicks() {
            return OptionalInt.of(CLOCK_FIXED_TICKS);
        }
    },
    BELL(0, 0, 0, 0) {
        @Override
        public int flatDurationBonusTicks(net.minecraft.util.RandomSource rng) {
            return BELL_BONUS_TICKS;
        }

        @Override
        public boolean announcesCast() {
            return true;
        }
    },
    COMPASS(0, 0, 0, 0) {
        @Override
        public OptionalInt fixedDurationTicks() {
            return OptionalInt.of(40 * 60 * 20);
        }
    },
    NETHERSTAR(-50, 25, 100, 0) {
        @Override
        public OptionalInt successCapPercent() {
            return OptionalInt.of(100);
        }
    },
    PRISMARINE_SHARD(-15, 0, 0, 0),
    QUARTZ(-20, 0, 0, 0) {
        @Override
        public boolean discoveredEffectsOnly() {
            return true;
        }
    },
    DRAGONS_BREATH(30, 0, 0, 10) {
        @Override
        public boolean splashToNearby() {
            return true;
        }
    },
    NETHERITE_INGOT(15, 0, 0, 10) {
        @Override
        public boolean bypassesWardAndJar() {
            return true;
        }
    },
    INK_SAC(35, 0, 0, 5) {
        @Override
        public boolean hidesStartTell() {
            return true;
        }
    },
    GLOW_INK_SAC(-10, 0, 0, 0) {
        @Override
        public boolean revealsEffectToTarget() {
            return true;
        }
    },
    RABBITS_FOOT(0, 0, 0, -15),
    ECHO_SHARD(10, 0, 0, 0) {
        @Override
        public boolean delaysTell() {
            return true;
        }
    },
    GOAT_HORN(-5, 0, 0, 0) {
        @Override
        public boolean loudTriggerTell() {
            return true;
        }
    },
    SUGAR(-10, -50, 10, 0),
    HONEYCOMB(20, -75, 0, 0) {
        @Override
        public boolean forcesBackfireZero() {
            return true;
        }
    },
    PAPER(0, 0, 0, 0) {
        @Override
        public boolean scribblesLedger() {
            return true;
        }
    },
    SLIME_BALL(60, 0, 0, 0) {
        @Override
        public int infectiousLevel() {
            return 1;
        }
    },
    SLIME_BLOCK(100, 0, 0, 0) {
        @Override
        public int infectiousLevel() {
            return 2;
        }
    },
    AMETHYST_SHARD(0, 0, 0, 0) {
        @Override
        public boolean discountsSameCategory() {
            return true;
        }
    },
    WITHER_ROSE(15, 0, 0, 0) {
        @Override
        public boolean disguisesCategory() {
            return true;
        }
    },
    // gunpowder, redstone and milk used to be modifiers, now they're sacrificial items
    RECOVERY_COMPASS(-15, 0, 0, 0) {
        @Override
        public boolean reappliesShortenedEffectOnCure() {
            return true;
        }
    },
    EYE_OF_ENDER(0, 0, 0, 0) {
        @Override
        public boolean reportsBlocks() {
            return true;
        }
    };

    // compile time constants so they're fine in the enum ctor
    private static final int CLOCK_FIXED_TICKS = 45 * 60 * 20;
    private static final int BELL_BONUS_TICKS = 15 * 60 * 20;

    private final int costDeltaPercent;
    private final int durationDeltaPercent;
    private final int successDeltaPercent;
    private final int backfireDeltaPercent;

    Modifier(int costDeltaPercent, int durationDeltaPercent, int successDeltaPercent, int backfireDeltaPercent) {
        this.costDeltaPercent = costDeltaPercent;
        this.durationDeltaPercent = durationDeltaPercent;
        this.successDeltaPercent = successDeltaPercent;
        this.backfireDeltaPercent = backfireDeltaPercent;
    }

    public int costDeltaPercent() {
        return costDeltaPercent;
    }

    public int durationDeltaPercent() {
        return durationDeltaPercent;
    }

    public int successDeltaPercent() {
        return successDeltaPercent;
    }

    public int backfireDeltaPercent() {
        return backfireDeltaPercent;
    }

    public OptionalInt fixedDurationTicks() {
        return OptionalInt.empty();
    }

    public OptionalInt successCapPercent() {
        return OptionalInt.empty();
    }

    public boolean discoveredEffectsOnly() {
        return false;
    }

    public boolean splashToNearby() {
        return false;
    }

    /** netherite ignores ward and jar, totem still works */
    public boolean bypassesWardAndJar() {
        return false;
    }

    public boolean hidesStartTell() {
        return false;
    }

    public boolean revealsEffectToTarget() {
        return false;
    }

    /** delays the tell, not the effect */
    public boolean delaysTell() {
        return false;
    }

    public boolean loudTriggerTell() {
        return false;
    }

    public boolean forcesBackfireZero() {
        return false;
    }

    public boolean reappliesShortenedEffectOnCure() {
        return false;
    }

    public boolean scribblesLedger() {
        return false;
    }

    public int flatDurationBonusTicks(net.minecraft.util.RandomSource rng) {
        return 0;
    }

    public boolean announcesCast() {
        return false;
    }

    public int infectiousLevel() {
        return 0;
    }

    public boolean discountsSameCategory() {
        return false;
    }

    public boolean disguisesCategory() {
        return false;
    }

    public boolean reportsBlocks() {
        return false;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
