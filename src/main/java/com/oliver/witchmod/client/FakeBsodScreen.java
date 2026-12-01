package com.oliver.witchmod.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import com.oliver.witchmod.WitchMod;

/**
 * bedrock moment's fake blue screen. rolls down from the top like a real one painting itself in, then sits there. no
 * buttons, no esc, it goes when the server says
 */
public final class FakeBsodScreen extends Screen {
    // native sizes so the stretch maps cleanly
    private static final ResourceLocation[] TEX = {
        tex("bsod_standard"), tex("bsod_funny1"), tex("bsod_funny2"), tex("bsod_funny3")
    };
    private static final int[][] DIM = {{1860, 908}, {1861, 913}, {1853, 910}, {1856, 908}};
    private static final long ROLL_MS = 550L;

    private final int variant;
    private long shownAtMs = -1L;

    public FakeBsodScreen(int variant) {
        super(CommonComponents.EMPTY);
        this.variant = Mth.clamp(variant, 0, TEX.length - 1);
    }

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "textures/gui/" + name + ".png");
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (shownAtMs < 0) {
            shownAtMs = System.currentTimeMillis();
        }
        g.fill(0, 0, this.width, this.height, 0xFF000000);

        float roll = Mth.clamp((System.currentTimeMillis() - shownAtMs) / (float) ROLL_MS, 0.0F, 1.0F);
        int revealY = (int) (this.height * roll);
        if (revealY <= 0) {
            return;
        }
        g.enableScissor(0, 0, this.width, revealY);
        g.fill(0, 0, this.width, this.height, 0xFF0000AA);  // classic blue in case the image is slow
        g.blit(TEX[variant], 0, 0, this.width, this.height, 0.0F, 0.0F, DIM[variant][0], DIM[variant][1], DIM[variant][0], DIM[variant][1]);
        g.disableScissor();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
