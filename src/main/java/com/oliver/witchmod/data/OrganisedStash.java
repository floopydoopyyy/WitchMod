package com.oliver.witchmod.data;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/**
 * organised's 9 extra slots, saved in an attachment. opens as a plain 1-row chest that saves back on close, no custom
 * screen needed
 */
public final class OrganisedStash {
    public static final int SIZE = 9;

    private OrganisedStash() {}

    public static void openMenu(ServerPlayer owner) {
        SimpleContainer container = openContainer(owner);
        owner.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new ChestMenu(MenuType.GENERIC_9x1, id, inv, container, 1),
                Component.translatable("witchmod.gui.stash")));
    }

    public static SimpleContainer openContainer(ServerPlayer owner) {
        SimpleContainer container = new SimpleContainer(SIZE) {
            @Override
            public void stopOpen(Player player) {
                super.stopOpen(player);
                save(owner, this);
            }
        };
        List<ItemStack> stored = owner.getData(WitchModAttachments.ORGANISED_ITEMS);
        for (int i = 0; i < SIZE && i < stored.size(); i++) {
            container.setItem(i, stored.get(i).copy());
        }
        return container;
    }

    private static void save(ServerPlayer owner, Container container) {
        List<ItemStack> items = new ArrayList<>(SIZE);
        for (int i = 0; i < SIZE; i++) {
            items.add(container.getItem(i).copy());
        }
        owner.setData(WitchModAttachments.ORGANISED_ITEMS, items);
    }

    /** losing the blessing spills the row into your inventory and drops whatever doesnt fit */
    public static void returnOrDrop(ServerPlayer owner) {
        for (ItemStack stored : owner.getData(WitchModAttachments.ORGANISED_ITEMS)) {
            if (stored.isEmpty()) {
                continue;
            }
            ItemStack remainder = stored.copy();
            owner.getInventory().add(remainder);  // mutates remainder to what didnt fit
            if (!remainder.isEmpty()) {
                owner.drop(remainder, false);
            }
        }
        owner.setData(WitchModAttachments.ORGANISED_ITEMS, List.of());
    }
}
