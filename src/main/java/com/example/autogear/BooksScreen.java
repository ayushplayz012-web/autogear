package com.example.autogear;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Shows how many books are needed, owned and still to buy. */
class BooksScreen extends Screen {
    /** Extra books you asked for. Key is "enchant level". */
    static final Map<String, Integer> SPARE = new LinkedHashMap<>();
    private static final int PER_PAGE = 7;

    private record Row(Holder<Enchantment> enchant, int level, int need) {
        String key() {
            return enchant.getRegisteredName() + " " + level;
        }
    }

    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();
    private int page;

    BooksScreen(Screen parent) {
        super(Component.literal("Books"));
        this.parent = parent;
    }

    /** Counts needed books. Gear that already has the enchant is skipped. */
    private void count() {
        GearPlan.refresh();
        Map<String, Row> found = new LinkedHashMap<>();
        GearPlan.SELECTED.forEach((slot, entry) -> {
            ItemStack gear = minecraft.player.getInventory().getItem(slot);
            entry.enchants.forEach((enchant, level) -> {
                if (EnchantmentHelper.getItemEnchantmentLevel(enchant, gear) >= level) return;
                Row row = new Row(enchant, level, 1);
                found.merge(row.key(), row, (a, b) -> new Row(a.enchant(), a.level(), a.need() + 1));
            });
        });
        rows.clear();
        rows.addAll(found.values());
    }

    private int owned(Row row) {
        int total = 0;
        var inventory = minecraft.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.is(Items.ENCHANTED_BOOK)) continue;
            ItemEnchantments stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
            if (stored.getLevel(row.enchant()) == row.level()) total += stack.getCount();
        }
        return total;
    }

    @Override
    protected void init() {
        count();
        int top = height / 2 - 100;
        page = Math.min(page, Math.max(0, (rows.size() - 1) / PER_PAGE));
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < rows.size(); i++) {
            String key = rows.get(page * PER_PAGE + i).key();
            int y = top + 30 + i * 20;
            addRenderableWidget(Button.builder(Component.literal("-"), b -> {
                SPARE.computeIfPresent(key, (k, v) -> v > 1 ? v - 1 : null);
            }).bounds(width / 2 + 112, y, 20, 18).build());
            addRenderableWidget(Button.builder(Component.literal("+"), b -> {
                SPARE.merge(key, 1, Integer::sum);
            }).bounds(width / 2 + 134, y, 20, 18).build());
        }

        int bottom = top + 180;
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> minecraft.setScreen(parent))
                .bounds(width / 2 - 154, bottom, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Previous page"), b -> turn(-1))
                .bounds(width / 2 - 50, bottom, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Next page"), b -> turn(1))
                .bounds(width / 2 + 54, bottom, 100, 20).build());
    }

    private void turn(int step) {
        int pages = Math.max(1, (rows.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.floorMod(page + step, pages);
        rebuildWidgets();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        int top = height / 2 - 100, left = width / 2 - 154;
        graphics.drawCenteredString(font, title, width / 2, top, 0xFFFFFFFF);
        graphics.drawString(font, "Need", left + 150, top + 16, 0xFFAAAAAA, true);
        graphics.drawString(font, "Have", left + 185, top + 16, 0xFFAAAAAA, true);
        graphics.drawString(font, "Buy", left + 225, top + 16, 0xFFAAAAAA, true);
        if (rows.isEmpty()) {
            graphics.drawCenteredString(font, "No books needed. Pick enchants with the Gear button.",
                    width / 2, top + 60, 0xFFFFFF55);
        }
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < rows.size(); i++) {
            Row row = rows.get(page * PER_PAGE + i);
            int y = top + 35 + i * 20;
            int need = row.need() + SPARE.getOrDefault(row.key(), 0);
            int have = owned(row);
            graphics.drawString(font, Enchantment.getFullname(row.enchant(), row.level()), left, y, 0xFFFFFFFF, true);
            graphics.drawString(font, String.valueOf(need), left + 155, y, 0xFFFFFFFF, true);
            graphics.drawString(font, String.valueOf(have), left + 190, y, 0xFFFFFFFF, true);
            graphics.drawString(font, String.valueOf(Math.max(0, need - have)), left + 230, y, 0xFFFFFF55, true);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}