package com.example.autogear;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** Pick enchants and levels, one selected item at a time. */
class EnchantScreen extends Screen {
    private final Screen parent;
    private final List<Integer> slots = new ArrayList<>(GearPlan.SELECTED.keySet());
    private int index;
    private String message = "Tap an enchant to change its level";

    EnchantScreen(Screen parent) {
        super(Component.literal("Choose Enchants"));
        this.parent = parent;
    }

    private ItemStack stack() {
        return minecraft.player.getInventory().getItem(slots.get(index));
    }

    @Override
    protected void init() {
        GearPlan.Entry entry = GearPlan.SELECTED.get(slots.get(index));
        List<Holder<Enchantment>> list = GearPlan.enchantsFor(stack());
        int top = height / 2 - 100;

        for (int i = 0; i < list.size(); i++) {
            Holder<Enchantment> enchant = list.get(i);
            Integer level = entry.enchants.get(enchant);
            Component label = level == null
                    ? Component.literal("").append(enchant.value().description()).append(": off")
                    : Component.literal("> ").append(Enchantment.getFullname(enchant, level));
            addRenderableWidget(Button.builder(label, b -> cycle(entry, enchant))
                    .bounds(width / 2 - 154 + (i % 2) * 156, top + 34 + (i / 2) * 22, 152, 20)
                    .build());
        }

        int bottom = top + 180;
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> minecraft.setScreen(parent))
                .bounds(width / 2 - 154, bottom, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Previous item"), b -> move(-1))
                .bounds(width / 2 - 50, bottom, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Next item"), b -> move(1))
                .bounds(width / 2 + 54, bottom, 100, 20).build());
    }

    /** off -> highest level -> ... -> level 1 -> off */
    private void cycle(GearPlan.Entry entry, Holder<Enchantment> enchant) {
        Integer level = entry.enchants.get(enchant);
        message = "Tap an enchant to change its level";
        if (level == null) {
            if (entry.enchants.keySet().removeIf(other -> !Enchantment.areCompatible(other, enchant))) {
                message = "Removed an enchant that clashes with this one";
            }
            entry.enchants.put(enchant, enchant.value().getMaxLevel());
        } else if (level > 1) {
            entry.enchants.put(enchant, level - 1);
        } else {
            entry.enchants.remove(enchant);
        }
        rebuildWidgets();
    }

    private void move(int step) {
        index = Math.floorMod(index + step, slots.size());
        rebuildWidgets();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        int top = height / 2 - 100;
        graphics.renderItem(stack(), width / 2 - 154, top);
        graphics.drawString(font, stack().getHoverName(), width / 2 - 132, top + 4, 0xFFFFFFFF, true);
        graphics.drawString(font, (index + 1) + " / " + slots.size(), width / 2 + 120, top + 4, 0xFFFFFFFF, true);
        graphics.drawCenteredString(font, message, width / 2, top + 20, 0xFFFFFF55);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
