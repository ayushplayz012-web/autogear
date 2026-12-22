package com.example.autogear;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** Remembers which gear and enchants you picked (until you leave the world). */
final class GearPlan {
    static final class Entry {
        final Item item;
        final Map<Holder<Enchantment>, Integer> enchants = new LinkedHashMap<>();

        Entry(Item item) {
            this.item = item;
        }
    }

    /** Key is the inventory slot of the item. */
    static final Map<Integer, Entry> SELECTED = new LinkedHashMap<>();
    private static Object world;

    private GearPlan() {}

    /** Forgets picks from another world, or for items that moved. */
    static void refresh() {
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level) {
            SELECTED.clear();
            world = mc.level;
        }
        SELECTED.entrySet().removeIf(e ->
                !mc.player.getInventory().getItem(e.getKey()).is(e.getValue().item));
    }

    /** Every non-curse enchant that fits this item. */
    static List<Holder<Enchantment>> enchantsFor(ItemStack stack) {
        if (stack.isEmpty()) return List.of();
        return Minecraft.getInstance().level.registryAccess()
                .lookupOrThrow(Registries.ENCHANTMENT)
                .listElements()
                .filter(h -> !h.is(EnchantmentTags.CURSE) && h.value().canEnchant(stack))
                .map(h -> (Holder<Enchantment>) h)
                .toList();
    }
}