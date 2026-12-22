package com.example.autogear;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Counts emeralds, books and XP bottles in your inventory. */
class ResourceScreen extends Screen {
    private static final Item[] ITEMS = {
            Items.EMERALD, Items.EMERALD_BLOCK, Items.BOOK, Items.ENCHANTED_BOOK, Items.EXPERIENCE_BOTTLE
    };

    private final Screen parent;

    ResourceScreen(Screen parent) {
        super(Component.literal("Resources"));
        this.parent = parent;
    }

    private int count(Item item) {
        int total = 0;
        var inventory = minecraft.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private int freeSlots() {
        int free = 0;
        for (int i = 0; i < 36; i++) {
            if (minecraft.player.getInventory().getItem(i).isEmpty()) free++;
        }
        return free;
    }

    @Override
    protected void init() {
        int left = width / 2 - 100, y = height / 2 + 70;
        add("Take from chests", left, y, 130, Bot::takeFromChests);
        add("Range -", left + 132, y, 33, () -> Bot.chestRange = Math.max(5, Bot.chestRange - 5));
        add("+", left + 167, y, 33, () -> Bot.chestRange = Math.min(50, Bot.chestRange + 5));
        add("Craft blocks", left, y + 22, 98, Bot::craftBlocks);
        add("Back", left + 102, y + 22, 98, () -> minecraft.setScreen(parent));
    }

    private void add(String label, int x, int y, int w, Runnable task) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> task.run()).bounds(x, y, w, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        int top = height / 2 - 100, left = width / 2 - 100;
        graphics.drawCenteredString(font, title, width / 2, top, 0xFFFFFFFF);
        for (int i = 0; i < ITEMS.length; i++) {
            ItemStack icon = new ItemStack(ITEMS[i]);
            int y = top + 20 + i * 20;
            graphics.renderItem(icon, left, y);
            graphics.drawString(font, icon.getHoverName(), left + 22, y + 4, 0xFFFFFFFF, true);
            graphics.drawString(font, String.valueOf(count(ITEMS[i])), left + 180, y + 4, 0xFFFFFF55, true);
        }
        int emeralds = count(Items.EMERALD) + 9 * count(Items.EMERALD_BLOCK);
        graphics.drawString(font, "Emeralds in total (with blocks): " + emeralds, left, top + 126, 0xFF55FF55, true);
        graphics.drawString(font, "Free inventory slots: " + freeSlots(), left, top + 140, 0xFFFFFFFF, true);
        graphics.drawString(font, "XP level: " + minecraft.player.experienceLevel
                + "   Chest range: " + Bot.chestRange, left, top + 154, 0xFFFFFFFF, true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
