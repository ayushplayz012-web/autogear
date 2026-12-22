package com.example.autogear;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Pick which of your worn or carried gear to enchant. */
class SelectScreen extends Screen {
    private static final int CELL = 24;
    private final Screen parent;
    private final List<Integer> slots = new ArrayList<>();
    private String message = "Tap items to select them";

    SelectScreen(Screen parent) {
        super(Component.literal("Select Gear"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        GearPlan.refresh();
        slots.clear();
        var inventory = minecraft.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (!GearPlan.enchantsFor(inventory.getItem(i)).isEmpty()) slots.add(i);
        }

        int y = height / 2 + 50;
        addRenderableWidget(Button.builder(Component.literal("Select All"), b -> {
            for (int slot : slots) select(slot);
        }).bounds(width / 2 - 154, y, 152, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Deselect All"), b -> GearPlan.SELECTED.clear())
                .bounds(width / 2 + 2, y, 152, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> minecraft.setScreen(parent))
                .bounds(width / 2 - 154, y + 24, 152, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Next"), b -> {
            if (GearPlan.SELECTED.isEmpty()) message = "Select at least one item first";
            else minecraft.setScreen(new EnchantScreen(this));
        }).bounds(width / 2 + 2, y + 24, 152, 20).build());
    }

    private void select(int slot) {
        ItemStack stack = minecraft.player.getInventory().getItem(slot);
        GearPlan.SELECTED.putIfAbsent(slot, new GearPlan.Entry(stack.getItem()));
    }

    private int cellX(int i) {
        return width / 2 - CELL * 9 / 2 + (i % 9) * CELL;
    }

    private int cellY(int i) {
        return height / 2 - 80 + (i / 9) * CELL;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 100, 0xFFFFFFFF);
        for (int i = 0; i < slots.size(); i++) {
            int x = cellX(i), y = cellY(i);
            boolean picked = GearPlan.SELECTED.containsKey(slots.get(i));
            graphics.fill(x, y, x + 22, y + 22, picked ? 0xFF33CC33 : 0xFF373737);
            graphics.fill(x + 2, y + 2, x + 20, y + 20, 0xFF8B8B8B);
            graphics.renderItem(minecraft.player.getInventory().getItem(slots.get(i)), x + 3, y + 3);
        }
        String text = slots.isEmpty() ? "No enchantable gear found" : message;
        graphics.drawCenteredString(font, text, width / 2, height / 2 + 40, 0xFFFFFF55);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (int i = 0; i < slots.size(); i++) {
            int x = cellX(i), y = cellY(i);
            if (event.x() >= x && event.x() < x + 22 && event.y() >= y && event.y() < y + 22) {
                int slot = slots.get(i);
                if (GearPlan.SELECTED.remove(slot) == null) select(slot);
                message = minecraft.player.getInventory().getItem(slot).getHoverName().getString();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}